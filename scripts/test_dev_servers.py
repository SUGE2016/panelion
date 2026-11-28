"""Exercise upgraded development servers over HTTP with untrusted requests."""

import http.client
import os
from pathlib import Path
import signal
import socket
import subprocess
import tempfile
import time
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1]


class DevServerContract:
    module = ""
    index = "/"

    @classmethod
    def setUpClass(cls):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            cls.port = sock.getsockname()[1]
        cls.marker = "private-" + uuid.uuid4().hex
        cls.canary = ROOT / cls.module / ".env.audit-canary"
        cls.canary.write_text(cls.marker)
        cls.log = tempfile.TemporaryFile(mode="w+")
        cls.process = subprocess.Popen(
            ["npm", "run", "dev", "--", "--host", "127.0.0.1", "--port", str(cls.port)],
            cwd=ROOT / cls.module,
            stdout=cls.log,
            stderr=cls.log,
            start_new_session=True,
        )
        cls.addClassCleanup(cls.cleanup)
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            try:
                status, _, body = cls.request(cls.index)
                if status == 200 and "<html" in body.lower():
                    return
            except (OSError, http.client.HTTPException):
                pass
            if cls.process.poll() is not None:
                break
            time.sleep(0.3)
        cls.log.seek(0)
        raise RuntimeError("Development server failed: " + cls.log.read()[-3000:])

    @classmethod
    def cleanup(cls):
        if cls.process.poll() is None:
            os.killpg(cls.process.pid, signal.SIGTERM)
            try:
                cls.process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(cls.process.pid, signal.SIGKILL)
                cls.process.wait()
        cls.log.close()
        cls.canary.unlink(missing_ok=True)

    @classmethod
    def request(cls, path, headers=None):
        connection = http.client.HTTPConnection("127.0.0.1", cls.port, timeout=10)
        try:
            connection.request("GET", path, headers=headers or {})
            response = connection.getresponse()
            return (
                response.status,
                dict(response.getheaders()),
                response.read().decode(errors="replace"),
            )
        finally:
            connection.close()

    def test_normal_index(self):
        status, _, body = self.request(self.index)
        self.assertEqual(status, 200)
        self.assertIn("<html", body.lower())

    def test_untrusted_host_is_rejected(self):
        status, _, _ = self.request(self.index, {"Host": "attacker.invalid"})
        self.assertEqual(status, 403)

    def test_untrusted_origin_has_no_cors_permission(self):
        _, headers, _ = self.request(self.index, {"Origin": "https://attacker.invalid"})
        headers = {key.lower(): value for key, value in headers.items()}
        self.assertNotIn(
            headers.get("access-control-allow-origin"), ["*", "https://attacker.invalid"]
        )

    def test_private_files_are_not_served(self):
        for path in ["/.env.audit-canary", "/../.env.audit-canary", "/@fs/" + str(self.canary)]:
            with self.subTest(path=path):
                _, _, body = self.request(path)
                self.assertNotIn(self.marker, body)


class ViewerDevServerTest(DevServerContract, unittest.TestCase):
    module = "maps-flexible-kanban-viewer"


class ManagerDevServerTest(DevServerContract, unittest.TestCase):
    module = "maps-flexible-kanban-manager"
    index = "/manager/"


if __name__ == "__main__":
    unittest.main()
