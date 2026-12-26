"""HTTP regression tests against isolated service and object-storage instances."""

import importlib.util
import io
import json
import os
from pathlib import Path
import urllib.request
import zipfile
import secrets
import unittest

from service_fixture import ROOT, ServiceFixture


class AuthorizationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.service = ServiceFixture().__enter__()
        cls.addClassCleanup(cls.service.close)

    def setUp(self):
        self.token = self.service.login()["access_token"]

    def test_realtime_replay_and_logout(self):
        path = "/realtime/stream"
        self.assertEqual(self.service.call(path)[0], 401)
        event = secrets.token_hex(6)
        for app, instance, value in [("a", "x", 0), ("a", "y", 1), ("b", "x", 2), ("a", "x", 3)]:
            payload = dict(appId=app, instanceId=instance, eventName=event, data=value)
            status, body = self.service.call("/workflow/callback", "POST", payload, self.token)
            self.assertEqual((status, body["code"]), (200, 0))
        request = urllib.request.Request(
            self.service.base + path, headers={"Authorization": "Bearer " + self.token}
        )
        with urllib.request.urlopen(request, timeout=5) as stream:
            replay = []
            for line in stream:
                if line.strip() == b"event:status":
                    break
                if line.startswith(b"data:"):
                    frame = json.loads(line[5:])
                    if frame.get("eventName") == event:
                        replay.append(frame["data"])
            self.assertEqual(replay, [1, 2, 3])
            self.assertEqual(self.service.call("/auth/logout", "POST", {}, self.token)[0], 200)
            self.assertNotIn(b"event:message", stream.read())
        self.assertEqual(self.service.call(path, token=self.token)[0], 401)

    def test_sso_provider_label(self):
        self.assertNotIn("providerName", self.service.call("/auth/sso")[1]["result"])
        with ServiceFixture(
            {
                "KANBAN_AUTH_SSO_ENABLED": "true",
                "KANBAN_AUTH_SSO_ISSUER_URI": "https://id.example",
                "KANBAN_AUTH_SSO_PROVIDER_NAME": " HQIT ",
            }
        ) as service:
            self.assertEqual("HQIT", service.call("/auth/sso")[1]["result"]["providerName"])

    def test_app_edit_conflict(self):
        from concurrent.futures import ThreadPoolExecutor
        from threading import Barrier

        def save(path, data):
            status, response = self.service.call(path, "PUT", data, self.token)
            self.assertEqual(status, 200)
            return response

        _, response = self.service.call(
            "/app", "POST", {"name": "Concurrent edit", "stats": {}}, self.token
        )
        app = response["result"]
        path = "/app?appId=" + app["id"]
        version = app["lastUpdateTime"]
        checked = path + "&expectedVersion=" + str(version)
        self.assertEqual(save(checked, dict(app, isRelease=True))["code"], -400)
        gate = Barrier(2)

        def edit(comment):
            gate.wait(timeout=5)
            return save(checked, dict(app, comment=comment, lastUpdateTime=0))

        with ThreadPoolExecutor(max_workers=2) as pool:
            replies = list(pool.map(edit, ("A", "B")))
        self.assertCountEqual([r["code"] for r in replies], [0, -409])
        winner = next(r["result"] for r in replies if r["code"] == 0)
        self.assertGreater(winner["lastUpdateTime"], version)
        self.assertEqual(save(checked, app)["code"], -409)
        _, listed = self.service.call("/app/list", token=self.token)
        current = next(row for row in listed["result"] if row["id"] == app["id"])
        self.assertEqual(current["comment"], winner["comment"])
        fresh = path + "&expectedVersion=" + str(current["lastUpdateTime"])
        self.assertEqual(save(fresh, dict(current, comment="merged"))["code"], 0)
        self.assertEqual(save(path, dict(current, comment="legacy"))["code"], 0)

    def test_anonymous_access_is_denied(self):
        cases = [
            ("/widgetGroups", "GET", None),
            ("/widgetGroups", "POST", {"name": "denied"}),
            ("/widgetGroups?groupId=none", "PUT", {"name": "denied"}),
            ("/widgetGroups?groupId=none", "DELETE", None),
            ("/auth/register", "POST", {"userName": "denied", "passWord": "unused"}),
            ("/app/list", "GET", None),
            ("/file/script?fileName=none", "GET", None),
        ]
        for path, method, body in cases:
            with self.subTest(path=path, method=method):
                self.assertEqual(401, self.service.call(path, method, body)[0])

    def test_local_file_routes_reject_traversal(self):
        marker = "isolated-test-file-must-not-be-readable"
        (self.service.directory / "boundary-secret.txt").write_text(marker)
        for endpoint in ["scriptscript", "imageimage"]:
            status, body = self.service.call(
                "/file/" + endpoint + "?fileName=../boundary-secret.txt", token=self.token
            )
            self.assertEqual(400, status)
            self.assertNotIn(marker, str(body))

    def test_malformed_token_has_json_error(self):
        status, body = self.service.call("/widgetGroups", token="invalid.jwt")
        self.assertEqual(401, status)
        self.assertEqual(401, body["code"])

    def test_authenticated_crud(self):
        call = self.service.call
        status, body = call("/widgetGroups", "POST", {"name": "generic-test"}, self.token)
        self.assertEqual((200, 0), (status, body["code"]))
        identifier = body["result"]["id"]
        self.assertEqual(
            0,
            call("/widgetGroups?groupId=" + identifier, "PUT", {"name": "updated"}, self.token)[1][
                "code"
            ],
        )
        rows = call("/widgetGroups", token=self.token)[1]["result"]
        self.assertTrue(any(row["id"] == identifier and row["name"] == "updated" for row in rows))
        self.assertEqual(
            0, call("/widgetGroups?groupId=" + identifier, "DELETE", token=self.token)[1]["code"]
        )

    def test_only_admin_can_register(self):
        username, password = "user-" + secrets.token_hex(4), secrets.token_urlsafe(20)
        self.assertEqual(
            0,
            self.service.call(
                "/auth/register", "POST", {"userName": username, "passWord": password}, self.token
            )[1]["code"],
        )
        user_token = self.service.login(username, password)["access_token"]
        self.assertEqual(
            403,
            self.service.call(
                "/auth/register",
                "POST",
                {"userName": "forbidden", "passWord": "unused"},
                user_token,
            )[0],
        )

    def test_application_package_expansion_limit(self):
        compressed = io.BytesIO()
        with zipfile.ZipFile(compressed, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("oversized", b"x" * (16 * 1024 * 1024 + 1))
        boundary = "test-" + secrets.token_hex(16)
        payload = (
            (
                "--"
                + boundary
                + '\r\nContent-Disposition: form-data; name="file"; filename="app.zip"\r\nContent-Type: application/zip\r\n\r\n'
            ).encode()
            + compressed.getvalue()
            + ("\r\n--" + boundary + "--\r\n").encode()
        )
        request = urllib.request.Request(
            self.service.base + "/app/package",
            data=payload,
            method="POST",
            headers={
                "Authorization": "Bearer " + self.token,
                "Content-Type": "multipart/form-data; boundary=" + boundary,
            },
        )
        with self.assertRaises(urllib.error.HTTPError) as error:
            urllib.request.urlopen(request, timeout=20)
        self.assertEqual(413, error.exception.code)

    def test_application_package_roundtrip(self):
        _, body = self.service.call(
            "/app", "POST", {"name": "package-test", "appType": "test"}, self.token
        )
        identifier = body["result"]["id"]
        headers = {"Authorization": "Bearer " + self.token}
        request = urllib.request.Request(
            self.service.base + "/app/package?appId=" + identifier, headers=headers
        )
        with urllib.request.urlopen(request, timeout=20) as response:
            original = response.read()
        filtered = self.service.call("/app/list?appType=another-type", token=self.token)[1][
            "result"
        ]
        self.assertFalse(any(row["id"] == identifier for row in filtered))
        renamed = io.BytesIO()
        with (
            zipfile.ZipFile(io.BytesIO(original)) as source,
            zipfile.ZipFile(renamed, "w") as target,
        ):
            for name in source.namelist():
                data = source.read(name)
                if name == "app.json":
                    app = json.loads(data)
                    app["name"] = "package-imported"
                    data = json.dumps(app).encode()
                target.writestr(name, data)
        boundary = "test-" + secrets.token_hex(16)
        payload = (
            (
                "--"
                + boundary
                + '\r\nContent-Disposition: form-data; name="file"; filename="app.zip"\r\nContent-Type: application/zip\r\n\r\n'
            ).encode()
            + renamed.getvalue()
            + ("\r\n--" + boundary + "--\r\n").encode()
        )
        headers["Content-Type"] = "multipart/form-data; boundary=" + boundary
        request = urllib.request.Request(
            self.service.base + "/app/package", data=payload, headers=headers, method="POST"
        )
        with urllib.request.urlopen(request, timeout=20) as response:
            body = json.load(response)
        self.assertEqual(0, body["code"], body)
        rows = self.service.call("/app/list", token=self.token)[1]["result"]
        self.assertTrue(
            any(row["name"] == "package-imported" and row["id"] != identifier for row in rows)
        )

    def test_api_documentation_requires_authentication(self):
        self.assertEqual(401, self.service.call("/v3/api-docs")[0])
        status, body = self.service.call("/v3/api-docs", token=self.token)
        self.assertEqual(200, status)
        self.assertTrue(body["openapi"].startswith("3."))
        self.assertIn("/auth/login", body["paths"])
        if output := os.environ.get("PANELION_OPENAPI_OUTPUT"):
            Path(output).write_text(json.dumps(body), encoding="utf-8")

    def test_soft_delete_app_hides_it_from_active_list(self):
        status, body = self.service.call(
            "/app", "POST", {"name": "soft-delete-test", "appType": "test"}, self.token
        )
        self.assertEqual((200, 0), (status, body["code"]))
        identifier = body["result"]["id"]
        status, body = self.service.call("/app?appId=" + identifier, "DELETE", token=self.token)
        self.assertEqual((200, 0), (status, body["code"]))
        rows = self.service.call("/app/list", token=self.token)[1]["result"]
        self.assertFalse(any(row["id"] == identifier for row in rows))

    def test_logout_revokes_token(self):
        self.assertEqual(0, self.service.call("/auth/logout", "POST", {}, self.token)[1]["code"])
        self.assertEqual(401, self.service.call("/widgetGroups", token=self.token)[0])

    def test_demo_is_published_and_repeatable(self):
        spec = importlib.util.spec_from_file_location("demo", ROOT / "examples/create_demo.py")
        demo = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(demo)
        demo.BASE = self.service.base
        created = demo.create(self.token)
        repeated = demo.create(self.token)
        self.assertEqual(created["app_id"], repeated["app_id"])
        self.assertTrue(repeated["reused"])
        apps = self.service.call("/app/list?type=1&isRelease=true", token=self.token)[1]["result"]
        self.assertTrue(any(app["id"] == created["app_id"] for app in apps))
        panels = self.service.call(
            "/panels?type=1&view=list&idType=page&id=" + created["page_id"], token=self.token
        )[1]["result"]
        components = [component for panel in panels for component in panel.get("components", [])]
        self.assertTrue(components, "Published page has no widgets")
        source = self.service.call(components[0]["src"], token=self.token)[1]
        self.assertEqual(0, source["code"])
        self.assertEqual((ROOT / "examples/dashboard.js").read_text(), source["result"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
