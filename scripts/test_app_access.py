"""Exercise App authorization against an isolated real service in both access modes."""

from service_fixture import ServiceFixture


def run(mode):
    with ServiceFixture(
        {
            "KANBAN_ACCESS_MODE": mode,
            "KANBAN_WORKFLOW_EDITOR_URL": "https://flows.example/red/",
            "KANBAN_SHELL_EMBED_ORIGINS": "https://reports.example,http://localhost:3100",
        }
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

        draft = call("/theme", "POST", {"name": "Unused theme", "global": {}})
        call("/theme?id=" + draft["id"], "DELETE")
        assert all(row["id"] != draft["id"] for row in call("/theme"))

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
        menus = "/settings/shell-embeds"
        item = {
            "id": "report",
            "name": "Report",
            "appId": a,
            "embed": {"src": "https://reports.example:443/view#/report"},
        }
        assert call("/nav")["manageEmbeds"] and not call("/nav", token=alice)["manageEmbeds"]
        call(menus, token="", status=401)
        call(menus + "?scope=other", token=bob, status=403)
        for url in (
            "javascript:alert(1)",
            "//reports.example",
            "https://reports.example.invalid",
            "https://reports.example:444",
            "https://user@reports.example",
            "http://reports.example",
            "http://localhost:3101",
            "https:////reports.example",
        ):
            call(menus, "POST", {**item, "embed": {"src": url}}, status=400)
        call(menus, "POST", {**item, "appId": "missing"}, status=400)
        if mode == "controlled":
            call(menus, "POST", {**item, "appId": ""}, status=400)
        saved = call(menus, "POST", item)
        assert saved["embed"]["src"] == item["embed"]["src"]
        path = menus + "/report"
        call(menus, "POST", item, alice, 403)
        call(path, "PUT", item, alice, 403)
        call(path, "DELETE", None, alice, 403)
        call(menus, "PUT", [], alice, 403)
        hidden = {
            **item,
            "id": "other",
            "visible": False,
            "embed": {"src": "http://localhost:3100"},
        }
        assert [r["id"] for r in call(menus, "PUT", [hidden, item])] == ["other", "report"]
        call(menus, "PUT", [item, item], status=400)
        assert [r["id"] for r in call(menus)] == ["other", "report"]
        assert [r["id"] for r in call(menus + "?visibleOnly=true")] == ["report"]
        call(path, "DELETE")
        call(menus, "POST", item)
        call(path, "PUT", {**item, "visible": False})
        assert call(menus + "?visibleOnly=true") == []
        call(path, "PUT", item)
        if mode == "shared":
            assert [r["id"] for r in call(menus, token=alice)] == ["report"]
        else:
            assert call(menus, token=alice) == []
            grant = "/api/access/apps/" + a + "/grants/alice"
            call(grant, "PUT", ["read"])
            assert [r["id"] for r in call(menus, token=alice)] == ["report"]
            assert call(menus + "?visibleOnly=false", token=bob) == []
            call(grant, "PUT", [])
            assert call(menus, token=alice) == []
        endpoint = "/api/access/apps/" + a + "/editor"
        call(endpoint, token="", status=401)
        assert call(endpoint)["url"] == "https://flows.example/red/"
        if mode == "shared":
            assert call(endpoint, token=alice)["enabled"]
            service.service_environment["KANBAN_SHELL_EMBED_ORIGINS"] = ""
            service.restart()
            assert call(menus, token=alice) == []
            assert call(menus + "?visibleOnly=true") == []
            assert all(row["blocked"] for row in call(menus))
            call(path, "PUT", item, status=400)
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
