import hashlib
import base64
import unittest
from urllib.parse import urlparse, parse_qs
from fastapi.testclient import TestClient
from test_login_boundary import idp


class OidcFlowTest(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(idp.app, base_url="https://idp.example.test")
        self.addCleanup(self.client.close)
        idp.CLIENTS["test-client"] = ["https://client.example.test/callback"]
        self.verifier = "v" * 43

    def tearDown(self):
        idp.sessions.clear()
        idp.codes.clear()
        idp.tokens.clear()

    def authorize(self):
        login = self.client.post("/login", data={"username": "test", "password": "密码"}, follow_redirects=False)
        self.assertEqual(302, login.status_code)
        challenge = base64.urlsafe_b64encode(hashlib.sha256(self.verifier.encode()).digest()).decode().rstrip("=")
        response = self.client.get("/authorize", params={"client_id": "test-client", "redirect_uri": "https://client.example.test/callback", "response_type": "code", "scope": "openid", "state": "state", "nonce": "nonce", "code_challenge": challenge, "code_challenge_method": "S256"}, follow_redirects=False)
        self.assertEqual(302, response.status_code)
        query = parse_qs(urlparse(response.headers["location"]).query)
        self.assertEqual(["state"], query["state"])
        return query["code"][0]

    def exchange(self, code, verifier):
        return self.client.post("/token", data={"grant_type": "authorization_code", "code": code, "client_id": "test-client", "redirect_uri": "https://client.example.test/callback", "code_verifier": verifier})

    def test_pkce_login_token_and_userinfo(self):
        code = self.authorize()
        response = self.exchange(code, self.verifier)
        self.assertEqual(200, response.status_code)
        token = response.json()
        claims = idp.jwt.decode(token["id_token"], idp.SECRET, algorithms=["HS256"], audience="test-client", issuer=idp.ISSUER)
        self.assertEqual("nonce", claims["nonce"])
        self.assertEqual(200, self.client.get("/userinfo", headers={"Authorization": "Bearer " + token["access_token"]}).status_code)
        self.assertEqual(400, self.exchange(code, self.verifier).status_code)

    def test_wrong_verifier_is_denied(self):
        self.assertEqual(400, self.exchange(self.authorize(), "wrong" * 10).status_code)

    def test_unregistered_redirect_is_denied(self):
        response = self.client.get("/authorize", params={"client_id": "test-client", "redirect_uri": "https://evil.test"}, follow_redirects=False)
        self.assertEqual(400, response.status_code)
