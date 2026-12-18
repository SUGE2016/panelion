import os
import sys
import tempfile
import unittest
from importlib import import_module
from pathlib import Path
from types import SimpleNamespace
from fastapi import HTTPException
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives import serialization

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))
_tmp = tempfile.TemporaryDirectory()
_key = Path(_tmp.name) / "key.pem"
_key.write_bytes(
    rsa.generate_private_key(public_exponent=65537, key_size=2048).private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()
    )
)
os.environ.update(
    IDP_ISSUER="https://idp.example.test", IDP_SIGNING_KEY_FILE=str(_key), IDP_CLIENTS_JSON="{}"
)
os.environ.pop("IDP_CLIENTS_FILE", None)
password_hash = import_module("di_identity.infrastructure.cryptography").password_hash
client = import_module("di_identity.authentication.client")
CLIENTS, origin = client.CLIENTS, client.origin


class LoginBoundaryTest(unittest.TestCase):
    def test_unicode_password(self):
        hashed = password_hash("测试-password-123")
        self.assertEqual(hashed, password_hash("测试-password-123", hashed.split(":")[0]))
        self.assertNotEqual(hashed, password_hash("错误-password-123", hashed.split(":")[0]))

    def test_password_hash_is_salted(self):
        self.assertNotEqual(password_hash("a-valid-password"), password_hash("a-valid-password"))

    def test_login_requires_matching_origin(self):
        origin(SimpleNamespace(headers={"origin": "https://idp.example.test"}))
        for supplied in [None, "https://evil.example.test"]:
            with self.assertRaises(HTTPException):
                origin(SimpleNamespace(headers={"origin": supplied}))

    def test_registered_redirect_origin_for_consent(self):
        from di_identity.authentication.oauth import redirect_ok, redirect_origin

        for uri, origin in [
            ("http://localhost:18294/sync/callback", "http://localhost:18294"),
            ("http://[::1]:8040/callback", "http://[::1]:8040"),
            ("https://app.example.org/auth?next=abc", "https://app.example.org"),
        ]:
            self.assertTrue(redirect_ok(uri))
            self.assertEqual(redirect_origin(uri), origin)
        for uri in ["https://example.org;data:/", "https://*.example.org/", "https://host:99999/", "https://host other/"]:
            self.assertFalse(redirect_ok(uri))
