"""Run against an isolated IdP database using IDP_TEST_* configuration."""

import base64
import hashlib
import json
import os
import secrets
import time
import unittest
import uuid
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from pathlib import Path

import psycopg


@unittest.skipUnless(os.environ.get("IDP_TEST_ISSUER"), "requires isolated IdP test configuration")
class OidcRevocationIntegrationTest(unittest.TestCase):
    def setUp(self):
        self.issuer = os.environ["IDP_TEST_ISSUER"]
        clients = json.loads(Path(os.environ["IDP_TEST_CLIENTS_FILE"]).read_text())
        self.clients = [
            (name, value["secret"])
            for name, value in clients.items()
            if value.get("token_endpoint_auth_method", "client_secret_basic")
            == "client_secret_basic"
        ][:2]
        self.assertEqual(2, len(self.clients))
        self.account = str(uuid.uuid4())
        self.sid = secrets.token_urlsafe(24)
        self.other_sid = secrets.token_urlsafe(24)
        self.refresh = secrets.token_urlsafe(48)
        self.access = secrets.token_urlsafe(32)
        with self.db() as db:
            db.execute(
                "INSERT INTO identity_account(id,username,password_hash) VALUES(%s,%s,%s)",
                (self.account, "revocation-test-" + self.account, "unusable-test-password"),
            )
            for sid in (self.sid, self.other_sid):
                db.execute(
                    "INSERT INTO identity_session(digest,account_id,expires_at,sid) VALUES(%s,%s,%s,%s)",
                    (self.digest(sid), self.account, int(time.time()) + 600, sid),
                )
            db.execute(
                "INSERT INTO identity_oidc_refresh(digest,account_id,client_id,sid,scope,expires_at) VALUES(%s,%s,%s,%s,%s,%s)",
                (
                    self.digest(self.refresh),
                    self.account,
                    self.clients[0][0],
                    self.sid,
                    "openid profile",
                    int(time.time()) + 600,
                ),
            )
            for token, client, sid in [
                (self.access, self.clients[0][0], self.sid),
                ("other-client-" + self.access, self.clients[1][0], self.sid),
                ("other-browser-" + self.access, self.clients[0][0], self.other_sid),
            ]:
                db.execute(
                    "INSERT INTO identity_token(digest,account_id,client_id,sid,expires_at) VALUES(%s,%s,%s,%s,%s)",
                    (self.digest(token), self.account, client, sid, int(time.time()) + 600),
                )

    def tearDown(self):
        with self.db() as db:
            for table in ("identity_token", "identity_oidc_refresh", "identity_session"):
                db.execute("DELETE FROM " + table + " WHERE account_id=%s", (self.account,))
            db.execute("DELETE FROM identity_account WHERE id=%s", (self.account,))

    def db(self):
        return psycopg.connect(os.environ["IDP_TEST_DATABASE_URL"])

    @staticmethod
    def digest(token):
        return hashlib.sha256(token.encode()).hexdigest()

    def request(self, path, data=None, client=0):
        headers = {}
        if client is not None:
            name, secret = self.clients[client]
            headers["Authorization"] = (
                "Basic " + base64.b64encode(f"{name}:{secret}".encode()).decode()
            )
        req = Request(
            self.issuer + path,
            data=urlencode(data).encode() if data is not None else None,
            headers=headers,
        )
        try:
            response = urlopen(req, timeout=5)
        except HTTPError as error:
            response = error
        with response:
            body = response.read()
            return response.status, json.loads(body) if body else None

    def renewal(self):
        return self.request(
            "/token", {"grant_type": "refresh_token", "refresh_token": self.refresh}
        )

    def test_discovery(self):
        status, body = self.request("/.well-known/openid-configuration", client=None)
        self.assertEqual(200, status)
        self.assertEqual(self.issuer + "/revoke", body["revocation_endpoint"])
        self.assertIn("client_secret_basic", body["revocation_endpoint_auth_methods_supported"])
        self.assertNotIn("none", body["revocation_endpoint_auth_methods_supported"])

    def test_revoke_and_repeat_preserve_other_apps_browsers_and_op_session(self):
        self.assertEqual(200, self.renewal()[0])
        for _ in range(2):
            self.assertEqual(
                (200, None),
                self.request(
                    "/revoke", {"token": self.refresh, "token_type_hint": "refresh_token"}
                ),
            )
        self.assertEqual((400, {"error": "invalid_grant"}), self.renewal())
        with self.db() as db:
            self.assertEqual(
                2,
                db.execute(
                    "SELECT count(*) FROM identity_token WHERE account_id=%s", (self.account,)
                ).fetchone()[0],
            )
            self.assertEqual(
                2,
                db.execute(
                    "SELECT count(*) FROM identity_session WHERE account_id=%s", (self.account,)
                ).fetchone()[0],
            )

    def test_authentication_and_client_ownership(self):
        self.assertEqual(
            (401, {"error": "invalid_client"}),
            self.request("/revoke", {"token": self.refresh}, client=None),
        )
        saved = self.clients[0]
        self.clients[0] = (saved[0], "wrong-secret")
        self.assertEqual(
            (401, {"error": "invalid_client"}), self.request("/revoke", {"token": self.refresh})
        )
        self.clients[0] = saved
        self.assertEqual((200, None), self.request("/revoke", {"token": self.refresh}, client=1))
        self.assertEqual(200, self.renewal()[0])

    def test_unknown_token_and_ignored_hint(self):
        self.assertEqual((200, None), self.request("/revoke", {"token": "unknown"}))
        self.assertEqual(200, self.renewal()[0])
        self.assertEqual(
            (200, None),
            self.request("/revoke", {"token": self.refresh, "token_type_hint": "unknown"}),
        )
        self.assertEqual((400, {"error": "invalid_grant"}), self.renewal())

    def test_missing_token(self):
        self.assertEqual((400, {"error": "invalid_request"}), self.request("/revoke", {}))
        self.assertEqual(200, self.renewal()[0])

    def test_invalid_refresh_errors(self):
        for value in ("", "unknown"):
            with self.subTest(token=value):
                self.assertEqual(
                    (400, {"error": "invalid_grant"}),
                    self.request("/token", {"grant_type": "refresh_token", "refresh_token": value}),
                )
        with self.db() as db:
            db.execute(
                "UPDATE identity_oidc_refresh SET expires_at=0 WHERE account_id=%s", (self.account,)
            )
        self.assertEqual((400, {"error": "invalid_grant"}), self.renewal())

    def test_disabled_account_and_expired_session_errors(self):
        with self.db() as db:
            db.execute("UPDATE identity_account SET enabled=false WHERE id=%s", (self.account,))
        self.assertEqual((400, {"error": "invalid_grant"}), self.renewal())
        with self.db() as db:
            db.execute("UPDATE identity_account SET enabled=true WHERE id=%s", (self.account,))
            db.execute(
                "UPDATE identity_session SET expires_at=0 WHERE account_id=%s", (self.account,)
            )
        self.assertEqual((400, {"error": "invalid_grant"}), self.renewal())
