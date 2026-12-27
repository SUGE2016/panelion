"""Exercise the supported S3 operations and upload limits through authenticated HTTP requests."""

import datetime
import hashlib
import hmac
import http.client
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
import unittest
import xml.etree.ElementTree as ET


class UploadLimitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        binary = os.environ.get(
            "KANBAN_TEST_S3",
            str(Path(__file__).resolve().parents[1] / "s3box/target/release/s3box"),
        )
        cls.directory = tempfile.TemporaryDirectory(prefix="kanban-upload-test-")
        Path(cls.directory.name, "bucket").mkdir()
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            cls.port = sock.getsockname()[1]
        cls.server = subprocess.Popen(
            [
                binary,
                "--bind",
                f"127.0.0.1:{cls.port}",
                "--data-dir",
                cls.directory.name,
                "--max-connections",
                "2",
                "--connection-timeout-seconds",
                "2",
                "--max-object-bytes",
                "16",
            ],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        for _ in range(100):
            try:
                with socket.create_connection(("127.0.0.1", cls.port), timeout=0.1):
                    return
            except OSError:
                time.sleep(0.05)
        cls.tearDownClass()
        raise RuntimeError("s3box did not start")

    @classmethod
    def tearDownClass(cls):
        cls.server.terminate()
        cls.server.wait(timeout=10)
        cls.directory.cleanup()

    def put(self, key, payload, chunked=False):
        status, _, body = self.request("PUT", "/bucket/" + key, payload, chunked=chunked)
        return status, body

    def request(self, method, target, payload=b"", *, chunked=False, byte_range=None):
        host = f"127.0.0.1:{self.port}"
        path, _, query = target.partition("?")
        stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
        date = stamp[:8]
        digest = hashlib.sha256(payload).hexdigest()
        names = "host;x-amz-content-sha256;x-amz-date"
        headers = f"host:{host}\nx-amz-content-sha256:{digest}\nx-amz-date:{stamp}\n"
        canonical = f"{method}\n{path}\n{query}\n{headers}\n{names}\n{digest}"
        scope = f"{date}/us-east-1/s3/aws4_request"
        signing = b"AWS4s3boxsecret"
        for part in [date, "us-east-1", "s3", "aws4_request"]:
            signing = hmac.new(signing, part.encode(), hashlib.sha256).digest()
        value = (
            f"AWS4-HMAC-SHA256\n{stamp}\n{scope}\n{hashlib.sha256(canonical.encode()).hexdigest()}"
        )
        signature = hmac.new(signing, value.encode(), hashlib.sha256).hexdigest()
        headers = {
            "Host": host,
            "x-amz-date": stamp,
            "x-amz-content-sha256": digest,
            "Authorization": f"AWS4-HMAC-SHA256 Credential=s3box/{scope}, SignedHeaders={names}, Signature={signature}",
        }
        if byte_range:
            headers["Range"] = "bytes=" + byte_range
        connection = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            body = [payload[:8], payload[8:]] if chunked else payload
            connection.request(method, target, body, headers, encode_chunked=chunked)
            response = connection.getresponse()
            return response.status, response.headers, response.read()
        finally:
            connection.close()

    def test_bucket_and_object_operations(self):
        self.assertEqual(self.request("PUT", "/matrix")[0], 200)
        self.assertEqual(self.request("HEAD", "/matrix")[0], 200)
        self.assertEqual(self.request("HEAD", "/absent")[0], 404)
        self.assertIn(b"NoSuchBucket", self.request("GET", "/absent/key")[2])
        self.assertIn(b"<Name>matrix</Name>", self.request("GET", "/")[2])
        self.assertIn(b"LocationConstraint", self.request("GET", "/matrix?location=")[2])
        for key in ["a/1", "a/2", "other"]:
            self.assertEqual(self.request("PUT", "/matrix/" + key, b"abc")[0], 200)
        for version in ["", "list-type=2&"]:
            status, _, body = self.request("GET", f"/matrix?{version}max-keys=1&prefix=a")
            self.assertEqual(status, 200, body)
            xml = ET.fromstring(body)
            self.assertEqual(xml.findtext("{*}IsTruncated"), "true")
            self.assertEqual([e.text for e in xml.findall(".//{*}Key")], ["a/1"])
        for _ in range(2):
            self.assertEqual(self.request("DELETE", "/matrix/a/1")[0], 204)
        self.assertEqual(self.request("HEAD", "/matrix/a/1")[0], 404)
        self.assertIn(b"NoSuchKey", self.request("GET", "/matrix/a/1")[2])

    def test_existing_object_crosses_chunk_and_upload_boundaries(self):
        data = bytes(range(256)) * 513 + b"end"
        Path(self.directory.name, "bucket", "existing-big").write_bytes(data)
        key = "/bucket/existing-big"
        etag = '"' + hashlib.md5(data, usedforsecurity=False).hexdigest() + '"'
        for method in ["HEAD", "GET"]:
            status, headers, body = self.request(method, key)
            self.assertEqual(status, 200)
            self.assertEqual(int(headers["Content-Length"]), len(data))
            self.assertEqual(headers["ETag"], etag)
            self.assertEqual(body, data if method == "GET" else b"")
        for spec, begin, end in [
            ("65535-65536", 65535, 65537),
            ("131072-", 131072, len(data)),
            ("-3", len(data) - 3, len(data)),
            ("0-999999", 0, len(data)),
        ]:
            status, headers, body = self.request("GET", key, byte_range=spec)
            self.assertEqual(status, 206)
            self.assertEqual(headers["Content-Range"], f"bytes {begin}-{end - 1}/{len(data)}")
            self.assertEqual(headers["ETag"], etag)
            self.assertEqual(body, data[begin:end])
        self.assertEqual(self.request("GET", key, byte_range=f"{len(data)}-")[0], 416)
        self.assertEqual(self.put("empty", b"")[0], 200)
        self.assertEqual(self.request("GET", "/bucket/empty")[2], b"")
        self.assertEqual(self.request("GET", "/bucket/empty", byte_range="-1")[0], 416)

    def test_connection_limit_and_deadline_release_slots(self):
        held = []
        try:
            for _ in range(2):
                sock = socket.create_connection(("127.0.0.1", self.port), timeout=1)
                sock.sendall(b"PUT /bucket/slow HTTP/1.1\r\n")
                held.append(sock)
            time.sleep(0.1)
            with socket.create_connection(("127.0.0.1", self.port), timeout=1) as extra:
                self.assertEqual(b"", extra.recv(1))
            time.sleep(2.1)
            self.assertEqual(200, self.put("after-deadline", b"ok")[0])
        finally:
            for sock in held:
                sock.close()

    def test_exact_limit_is_accepted(self):
        status, _ = self.put("exact", b"x" * 16)
        self.assertEqual(status, 200)
        self.assertEqual(Path(self.directory.name, "bucket/exact").read_bytes(), b"x" * 16)

    def test_declared_oversize_preserves_existing_object(self):
        self.assertEqual(self.put("existing", b"original")[0], 200)
        status, body = self.put("existing", b"x" * 17)
        self.assertEqual(status, 400)
        self.assertIn(b"EntityTooLarge", body)
        self.assertEqual(Path(self.directory.name, "bucket/existing").read_bytes(), b"original")

    def test_chunked_oversize_cannot_bypass_limit(self):
        status, body = self.put("chunked-big", b"x" * 17, True)
        self.assertEqual(status, 411)
        self.assertIn(b"MissingContentLength", body)
        self.assertFalse(Path(self.directory.name, "bucket/chunked-big").exists())
        self.assertFalse(list(Path(self.directory.name, "bucket").glob(".s3box-tmp-*")))


if __name__ == "__main__":
    unittest.main(verbosity=2)
