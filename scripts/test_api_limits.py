"""Real Tomcat request limits, trusted-proxy boundaries and credential-free audit records."""

import http.client
import json
import secrets
import time
from urllib.parse import urlsplit

from service_fixture import ServiceFixture


def request(service, path, method="POST", body=None, token=None, forwarded=None):
    base = urlsplit(service.base)
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if forwarded:
        headers["X-Forwarded-For"] = forwarded
    client = http.client.HTTPConnection(base.hostname, base.port, timeout=10)
    try:
        client.request(method, base.path + path, json.dumps(body) if body else None, headers)
        response = client.getresponse()
        raw = response.read()
        if response.status == 429:
            assert int(response.getheader("Retry-After")) > 0
            assert json.loads(raw)["code"] == 429
        return response.status, response.getheader("X-Request-Id")
    finally:
        client.close()


def audit(service):
    return "".join(p.read_text() for p in (service.directory / "logs/audit").glob("*.log"))


def fresh_window(seconds):
    # Keep the assertion burst away from a fixed-window boundary, including on shared CI runners.
    time.sleep(seconds - time.time() % seconds + 0.05)


def direct():
    with ServiceFixture(
        {
            "KANBAN_LIMITS_SECONDS": "4",
            "KANBAN_LIMITS_LOGIN": "4",
            "KANBAN_LIMITS_WRITE": "1",
            "KANBAN_LIMITS_COSTLY": "1",
            "SERVER_FORWARD_HEADERS_STRATEGY": "none",
        }
    ) as service:
        login = service.login()
        token = login["access_token"]
        secret = secrets.token_urlsafe(24)
        # Changing client-provided headers cannot reset the direct peer's bucket.
        fresh_window(4)
        for i in range(5):
            status, denied = request(
                service,
                "/auth/login",
                body={"username": "absent", "password": secret},
                forwarded=f"192.0.2.{i + 1}",
            )
            assert status == (200 if i < 4 else 429)
        assert denied
        assert request(service, "/auth/sso/callback?code=" + secret, "GET")[0] == 429
        assert request(service, "/auth/sso", "GET")[0] == 200

        # Other categories remain available. The first write is an authenticated operation.
        assert (
            request(service, "/theme", body={"name": "Test", "global": {}}, token=token)[0] == 200
        )
        assert request(service, "/auth/register", body={}, token=token)[0] == 429
        assert request(service, "/handlers", "GET", token=token)[0] == 200
        assert request(service, "/api/v2/workflow/targets", "GET", token=token)[0] == 429
        assert request(service, "/auth/logout", token=token)[0] == 200

        # On the next window the same IP can try again.
        fresh_window(4)
        assert request(service, "/auth/sso/callback?code=" + secret, "GET")[0] == 200
        assert (
            request(service, "/auth/login", body={"username": "absent", "password": secret})[0]
            == 200
        )
        assert request(service, "/theme", token=token)[0] == 401
        log = audit(service)
        assert any("id=" + denied + " " in line and "http=429" in line for line in log.splitlines())
        assert any(
            "operation=AuthController.login " in line and "code=-1" in line
            for line in log.splitlines()
        )
        assert any(
            "category=write" in line
            and "actor=" + login["user_id"] + " " in line
            and "http=200 code=0" in line
            for line in log.splitlines()
        )
        assert "http=401" in log and "client=127.0.0.1" in log
        assert "192.0.2." not in log
        for value in (secret, service.password, token, "Bearer ", "password", "access_token"):
            assert value not in log
        assert "category=login" not in (service.directory / "service.log").read_text()
        print(
            "PASS: separate limits, recovery, logout, business status, correlation and audit redaction",
            flush=True,
        )


def proxy():
    with ServiceFixture(
        {
            "KANBAN_LIMITS_SECONDS": "4",
            "KANBAN_LIMITS_LOGIN": "3",
            "SERVER_FORWARD_HEADERS_STRATEGY": "native",
            "SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES": r"127\.0\.0\.1",
        }
    ) as service:

        def attempt(chain):
            return request(service, "/auth/login", body={"username": "absent"}, forwarded=chain)[0]

        fresh_window(4)
        for i in range(3):
            assert attempt(f"203.0.113.{i + 1}, 192.0.2.5") == 200
        assert attempt("203.0.113.20, 192.0.2.5") == 429
        assert attempt("192.0.2.6") == 200
        entries = audit(service)
        assert "client=192.0.2.5 " in entries and "client=192.0.2.6 " in entries
        assert "203.0.113." not in entries
        print("PASS: trusted proxy, independent end clients and untrusted earlier hops")


if __name__ == "__main__":
    direct()
    proxy()
