import importlib.util
import os
from pathlib import Path
import unittest
from unittest.mock import patch


with patch.dict(
    os.environ,
    {
        "IDP_SECRET": "test-only-secret-32-bytes-minimum-length",
        "IDP_USERS": "test:密码",
        "IDP_ISSUER": "https://idp.example.test",
    },
):
    spec = importlib.util.spec_from_file_location(
        "idp_test_app", Path(__file__).resolve().parents[1] / "app.py"
    )
    idp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(idp)


class LoginBoundaryTest(unittest.TestCase):
    def tearDown(self):
        idp.sessions.clear()

    def test_unicode_password_can_login(self):
        response = idp.login("test", "密码", "client_id=kanban")
        self.assertEqual(302, response.status_code)
        self.assertEqual(1, len(idp.sessions))

    def test_wrong_unicode_password_returns_401(self):
        self.assertEqual(401, idp.login("test", "错误密码", "").status_code)
        self.assertFalse(idp.sessions)

    def test_https_cookie_is_secure_and_http_only(self):
        cookie = idp.login("test", "密码", "").headers["set-cookie"].lower()
        self.assertIn("secure", cookie)
        self.assertIn("httponly", cookie)

    def test_local_http_development_login_remains_usable(self):
        with patch.object(idp, "ISSUER", "http://127.0.0.1:8090"):
            self.assertNotIn("secure", idp.login("test", "密码", "").headers["set-cookie"].lower())
