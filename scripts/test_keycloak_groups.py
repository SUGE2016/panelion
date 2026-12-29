"""Test group changes through an isolated Keycloak realm, OIDC, and Panelion."""

import json
import os
import secrets
import urllib.parse
import urllib.request

from playwright.sync_api import sync_playwright
from service_fixture import ServiceFixture


def main():
    base = os.environ["TEST_KEYCLOAK"].rstrip("/")
    assert urllib.parse.urlsplit(base).hostname == "127.0.0.1"
    realm = "panelion-" + secrets.token_hex(5)
    password = secrets.token_urlsafe(24)
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def directory(path, method="GET", body=None):
        auth = urllib.parse.urlencode(
            dict(
                username="testadmin",
                password=os.environ["TEST_KEYCLOAK_PASSWORD"],
                client_id="admin-cli",
                grant_type="password",
            )
        ).encode()
        with client.open(
            base + "/realms/master/protocol/openid-connect/token", auth, timeout=15
        ) as r:
            token = json.load(r)["access_token"]
        req = urllib.request.Request(
            base + "/admin/realms" + path,
            method=method,
            data=json.dumps(body).encode() if body is not None else None,
            headers={"Content-Type": "application/json", "Authorization": "Bearer " + token},
        )
        with client.open(req, timeout=20) as r:
            data = r.read()
            return json.loads(data) if data else None

    fixture = ServiceFixture({"SERVER_ADDRESS": "127.0.0.1", "KANBAN_ACCESS_MODE": "controlled"})
    callback = fixture.base + "/auth/sso/callback"
    directory(
        "",
        "POST",
        {
            "realm": realm,
            "enabled": True,
            "sslRequired": "none",
            "groups": [{"name": "designers"}],
            "users": [
                {
                    "username": "designer",
                    "enabled": True,
                    "firstName": "Test",
                    "lastName": "User",
                    "email": "designer@example.invalid",
                    "emailVerified": True,
                    "credentials": [{"type": "password", "value": password, "temporary": False}],
                }
            ],
            "clients": [
                {
                    "clientId": "kanban",
                    "enabled": True,
                    "publicClient": True,
                    "redirectUris": [callback],
                    "standardFlowEnabled": True,
                    "attributes": {"pkce.code.challenge.method": "S256"},
                    "protocolMappers": [
                        {
                            "name": "groups",
                            "protocol": "openid-connect",
                            "protocolMapper": "oidc-group-membership-mapper",
                            "config": {
                                "claim.name": "groups",
                                "full.path": "false",
                                "userinfo.token.claim": "true",
                                "id.token.claim": "false",
                                "access.token.claim": "false",
                            },
                        }
                    ],
                }
            ],
        },
    )
    path = "/" + realm
    try:
        uid = directory(path + "/users?username=designer")[0]["id"]
        gid = directory(path + "/groups")[0]["id"]
        membership = f"{path}/users/{uid}/groups/{gid}"
        with fixture as service:
            admin = service.login()["access_token"]

            def call(url, token=admin, body=None, status=200, method=None):
                code, data = service.call(
                    url, method or ("POST" if body is not None else "GET"), body, token
                )
                assert code == status, (url, code)
                if status == 200:
                    assert data.get("code", 0) == 0, url
                    return data.get("result", data)

            def publish(name):
                app = call("/app", body={"name": name, "stats": {}})
                call("/app/publishApp", body={"id": app["id"]})
                call("/app?appId=" + app["id"], body=dict(app, isRelease=True), method="PUT")
                return app["id"]

            visible, other = publish("Visible"), publish("Other")
            service.service_environment.update(
                KANBAN_AUTH_SSO_ENABLED="true",
                KANBAN_AUTH_SSO_ISSUER_URI=base + "/realms/" + realm,
                KANBAN_AUTH_SSO_REDIRECT_URI=callback,
                KANBAN_AUTH_SSO_POST_LOGIN_REDIRECT="",
                KANBAN_EDITOR_GROUPS=json.dumps({"designers": [visible]}),
            )
            service.restart()
            with sync_playwright() as pw:
                browser = pw.chromium.launch()
                for action in (None, "PUT", "DELETE"):
                    if action:
                        directory(membership, action)
                    page = browser.new_page()
                    page.goto(service.base + "/auth/sso/authorize")
                    page.locator("#username").fill("designer")
                    page.locator("#password").fill(password)
                    with page.expect_response(lambda r: r.url.startswith(callback)) as resp:
                        page.locator("#kc-login").click()
                    data = resp.value.json()
                    assert data["code"] == 0, data.get("code")
                    session = data["result"]["access_token"]
                    page.close()
                    api = "/api/v2/workflow/"
                    targets = api + "targets"
                    assert not call(targets, session)["items"]
                    editor = call(api + "delegations", session, {})["token"]
                    apps = [item["id"] for item in call(targets, editor)["items"]]
                    assert apps == ([visible] if action == "PUT" else [])
                    call(targets + "?appId=" + other, editor, status=404)
                    call(api + "drafts", editor, status=401)
                    call("/auth/logout", session, {})
                    call(targets, editor, status=401)
                    print(
                        "PASS",
                        action or "initial",
                        "targets",
                        len(apps),
                        "cross-app denied, logged out",
                    )
                browser.close()
    finally:
        directory(path, "DELETE")


if __name__ == "__main__":
    main()
