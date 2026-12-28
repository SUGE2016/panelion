"""Exercise editor-only tokens with a loopback OIDC UserInfo fixture."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import threading
from urllib.parse import parse_qs, urlsplit
from service_fixture import ServiceFixture


def exercise():
    class Provider(BaseHTTPRequestHandler):
        def reply(self, value):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps(value).encode())

        def do_GET(self):
            if self.path == "/.well-known/openid-configuration":
                self.reply(
                    {
                        "issuer": issuer,
                        "authorization_endpoint": issuer + "/login",
                        "token_endpoint": issuer + "/token",
                        "userinfo_endpoint": issuer + "/userinfo",
                    }
                )
            elif self.path.startswith("/login?"):
                query = parse_qs(urlsplit(self.path).query)
                assert query["code_challenge_method"] == ["S256"]
                self.send_response(302)
                self.send_header(
                    "Location",
                    service.base + "/auth/sso/callback?code=fixture&state=" + query["state"][0],
                )
                self.end_headers()
            else:
                assert (
                    self.path == "/userinfo" and self.headers["Authorization"] == "Bearer fixture"
                )
                self.reply({"sub": "42", "preferred_username": "designer", "groups": groups})

        def do_POST(self):
            assert self.path == "/token"
            assert "code_verifier" in parse_qs(
                self.rfile.read(int(self.headers["Content-Length"])).decode()
            )
            self.reply({"access_token": "fixture"})

        def log_message(self, *args):
            pass

    with ThreadingHTTPServer(("127.0.0.1", 0), Provider) as idp:
        issuer = f"http://127.0.0.1:{idp.server_port}"
        groups = ["designers"]
        threading.Thread(target=idp.serve_forever, daemon=True).start()
        try:
            with ServiceFixture(
                {
                    "KANBAN_ACCESS_MODE": "controlled",
                    "KANBAN_AUTH_SSO_ENABLED": "true",
                    "KANBAN_AUTH_SSO_ISSUER_URI": issuer,
                    "KANBAN_AUTH_SSO_POST_LOGIN_REDIRECT": "",
                }
            ) as service:
                admin = service.login()["access_token"]

                def call(path, token=admin, body=None, status=200, method=None):
                    code, result = service.call(
                        path, method or ("POST" if body is not None else "GET"), body, token
                    )
                    assert code == status, (path, code)
                    if status != 200:
                        return
                    if "code" in result:
                        assert result["code"] == 0, path
                        return result["result"]
                    return result

                def published(name):
                    app = call("/app", body={"name": name, "stats": {}})
                    call("/app/publishApp", body={"id": app["id"]})
                    call("/app?appId=" + app["id"], body=dict(app, isRelease=True), method="PUT")
                    return app["id"]

                visible = published("Visible")
                hidden = published("Other")
                service.service_environment["KANBAN_EDITOR_GROUPS"] = json.dumps(
                    {"designers": [visible]}
                )
                service.restart()
                base = "/api/v2/workflow/"
                targets = base + "targets"

                def delegate(token):
                    return call("/api/v2/workflow/delegations", token, {})["token"]

                session = call("/auth/sso/authorize", None)["access_token"]
                assert call(targets, session)["items"] == []
                editor = delegate(session)
                assert [item["id"] for item in call(targets, editor)["items"]] == [visible]
                call(targets + "?appId=" + visible, editor)
                call(targets + "?appId=" + hidden, editor, status=404)
                call(base + "drafts", editor, status=401)
                call("/api/v2/workflow/delegations", editor, {}, 401)
                call("/app", editor, {"name": "forbidden"}, 401)
                call(base + "subscriptions", editor, {}, 401)
                call("/auth/logout", session, {})
                call(targets, editor, status=401)
                groups.clear()
                fresh = call("/auth/sso/authorize", None)["access_token"]
                assert not call(targets, delegate(fresh))["items"]
                for name in ("local", "nodered"):
                    call("/auth/register", body={"userName": name, "passWord": service.password})
                call(
                    "/api/v2/workflow/delegations",
                    service.login("nodered")["access_token"],
                    {},
                    403,
                )
                local = call(
                    "/auth/login",
                    None,
                    {
                        "username": "local",
                        "password": service.password,
                        "purpose": "workflow.targets",
                        "groups": ["designers"],
                    },
                )["token"]
                assert not call(targets, local)["items"]
                path = "/api/access/apps/" + visible + "/grants/local"
                call(path, body=["read", "edit"], method="PUT")
                assert len(call(targets, local)["items"]) == 1
                call(path, body=["read"], method="PUT")
                assert not call(targets, local)["items"]
                print("PASS: editor purpose, live App grants, UserInfo mapping, parent logout")
        finally:
            idp.shutdown()


if __name__ == "__main__":
    exercise()
