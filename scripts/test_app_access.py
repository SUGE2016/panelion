"""Exercise App authorization against an isolated real service in both access modes."""

from service_fixture import ServiceFixture


def run(mode):
    with ServiceFixture(
        {"KANBAN_ACCESS_MODE": mode, "KANBAN_WORKFLOW_EDITOR_URL": "https://flows.example/red/"}
    ) as service:
        admin = service.login()["access_token"]
        for name in ("alice", "bob"):
            status, data = service.call(
                "/auth/register", "POST", {"userName": name, "passWord": service.password}, admin
            )
            assert status == 200 and data["code"] == 0
        alice = service.login("alice")["access_token"]
        bob = service.login("bob")["access_token"]

        def call(path, method="GET", body=None, token=admin, status=200):
            actual, data = service.call(path, method, body, token)
            assert actual == status, (path, actual, data)
            if actual == 200 and "code" in data:
                assert data["code"] == 0, (path, data)
                return data.get("result")
            return data

        apps, pages = [], []
        for name in ("A", "B"):
            app = call("/app", "POST", {"name": name, "appType": "access-test", "stats": {}})
            page = call(
                "/pages",
                "POST",
                {
                    "appId": app["id"],
                    "name": name,
                    "title": name,
                    "styles": {},
                    "options": {},
                    "navcomponent": {},
                },
            )
            apps.append(app)
            pages.append(page)
        a, b = (item["id"] for item in apps)
        pa, pb = (item["id"] for item in pages)
        endpoint = "/api/access/apps/" + a + "/editor"
        call(endpoint, token="", status=401)
        assert call(endpoint)["url"] == "https://flows.example/red/"
        if mode == "shared":
            assert call(endpoint, token=alice)["enabled"]
            assert len(call("/app/list", token=alice)) == 2
            call("/pages/" + pb, token=alice)
            call("/api/access/apps/" + a + "/grants/alice", "PUT", ["manage"], alice, 403)
            print(
                "PASS: shared mode retains shared App access and protects grant changes", flush=True
            )
            return
        assert call("/app/list", token=alice) == []
        call("/pages/" + pa, token=alice, status=403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read"])
        call("/api/access/apps/" + b + "/grants/bob", "PUT", ["read", "edit"])
        assert [row["id"] for row in call("/app/list", token=alice)] == [a]
        assert [row["id"] for row in call("/app/list", token=bob)] == [b]
        call("/pages/" + pa, token=alice)
        call(endpoint, token=alice, status=403)
        call("/pages/" + pb, token=alice, status=403)
        call("/pages?appId=" + b, token=alice, status=403)
        call("/pages", "POST", {"appId": a, "name": "forbidden"}, alice, 403)
        call("/app/publishApp", "POST", {"id": a}, alice, 403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["manage"], alice, 403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "edit"])
        assert call(endpoint, token=alice)["enabled"]
        call("/api/access/apps/" + b + "/editor", token=alice, status=403)
        call("/app/package?appId=" + a, token=alice, status=403)
        changed = dict(pages[0], title="Edited")
        call("/pages?pageId=" + pa, "PUT", changed, alice)
        call("/pages?pageId=" + pa, "PUT", dict(changed, appId=b), alice, 403)
        call("/pages", "POST", dict(changed, id=pb), alice, 403)
        call(
            "/app/event",
            "POST",
            {
                "eventName": "test",
                "target": {"appId": a, "pageId": pb, "widgetId": "fake"},
                "data": {},
            },
            alice,
            403,
        )
        call("/app/publishApp", "POST", {"id": a}, alice, 403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "edit", "publish"])
        call("/app/publishApp", "POST", {"id": a}, alice)
        call("/workflow/records", token=alice, status=403)
        call("/workflow/records/latest", token=alice, status=403)
        call("/realtime/stream", token=alice, status=403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "manage"])
        call("/api/access/apps/" + a + "/grants/bob", "PUT", ["read"], alice)
        call("/pages/" + pa, token=bob)
        call("/api/access/apps/" + b + "/grants/alice", "PUT", ["read"], alice, 403)
        call("/api/access/apps/" + a + "/grants/bob", "PUT", [], alice)
        call("/pages/" + pa, token=bob, status=403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", [])
        assert call("/app/list", token=alice) == []
        call(endpoint, token=alice, status=403)
        call("/pages/" + pa, token=alice, status=403)
        print(
            "PASS: controlled mode lists, read/edit/publish/manage, cross-App IDs, grant revocation and legacy global-feed denial",
            flush=True,
        )


if __name__ == "__main__":
    run("shared")
    run("controlled")
