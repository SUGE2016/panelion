"""Exercise S3 upload limits through authenticated HTTP requests."""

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
        host = f"127.0.0.1:{self.port}"
        path = "/bucket/" + key
        stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
        date = stamp[:8]
        digest = hashlib.sha256(payload).hexdigest()
        names = "host;x-amz-content-sha256;x-amz-date"
        headers = f"host:{host}\nx-amz-content-sha256:{digest}\nx-amz-date:{stamp}\n"
        canonical = f"PUT\n{path}\n\n{headers}\n{names}\n{digest}"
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
        connection = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            body = [payload[:8], payload[8:]] if chunked else payload
            connection.request("PUT", path, body, headers, encode_chunked=chunked)
            response = connection.getresponse()
            return response.status, response.read()
        finally:
            connection.close()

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
