"""Exercise App authorization against an isolated real service in both access modes."""

import json
import threading
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from service_fixture import ServiceFixture


class Catalog(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b'{"result":[{"bpmnResourceId":"double"},{"bpmnResourceId":"alternate"}]}')

    def log_message(self, *args):
        pass


def attachment(service, token, app, attachment_id=None, status=200):
    path = service.base + "/api/v1/apps/" + app + "/attachments"
    headers = {"Authorization": "Bearer " + token} if token else {}
    payload = b"\x00private test\xff"
    body = None
    if attachment_id:
        path += "/" + attachment_id
    else:
        headers["Content-Type"] = "multipart/form-data; boundary=test"
        body = (
            b'--test\r\nContent-Disposition: form-data; name="file"; filename="data.bin"\r\n'
            b"Content-Type: application/octet-stream\r\n\r\n" + payload + b"\r\n--test--\r\n"
        )
    request = urllib.request.Request(path, headers=headers, data=body)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            assert response.status == status, response.status
            if attachment_id:
                assert "no-store" in response.headers["Cache-Control"]
                assert response.headers["Content-Disposition"].startswith("attachment")
                assert response.read() == payload
            else:
                result = json.load(response)["result"]
                assert result["appId"] == app and result["size"] == len(payload)
                return result["id"]
    except urllib.error.HTTPError as error:
        assert error.code == status, (status, error.code)


def run(mode, catalog_url=""):
    with ServiceFixture(
        {
            "KANBAN_ACCESS_MODE": mode,
            "KANBAN_WORKFLOW_EDITOR_URL": "https://flows.example/red/",
            "KANBAN_WORKFLOW_TYPE": "bpmn" if catalog_url else "noop",
            "KANBAN_WORKFLOW_BPMN_CATALOG_URL": catalog_url,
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
        handlers = "/api/v1/access/apps/" + a + "/handlers"
        call(handlers, token="", status=401)
        grants = "/api/v1/access/apps/" + a + "/handler-grants"
        if mode == "controlled":
            assert call(handlers) == []
            call(grants, "PUT", ["navigate", "refresh"])
        assert {"navigate", "refresh"} <= {h["name"] for h in call(handlers)}
        call(endpoint, token="", status=401)
        assert call(endpoint)["url"] == "https://flows.example/red/"
        if mode == "shared":
            assert call(handlers, token=alice) == call("/handlers", token=alice)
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
            attachment(service, admin, a, status=403)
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
        limits = f"/api/v2/access/apps/{a}/pages/{pa}/limits"
        limit = limits + "/alice"
        call(limit, "PUT", [], alice, 403)
        call(limit.replace(pa, pb), "PUT", [], status=403)
        call(limit, "PUT", ["execute"], status=400)
        call(limit, "PUT", ["manage"], status=400)
        call(limit, "PUT", [])
        assert call(limits)[0]["subject"] == "alice"
        assert call("/pages?appId=" + a, token=alice) == []
        call("/pages/" + pa, token=alice, status=403)
        call("/panels?type=0&view=list&idType=page&id=" + pa, token=alice, status=403)
        call(f"/app/event?appId={a}&pageId={pa}", token=alice, status=403)
        call(limit, "DELETE")
        assert call(limits) == []
        call("/pages/" + pa, token=alice)
        call(handlers, token=alice, status=403)
        call(endpoint, token=alice, status=403)
        call("/pages/" + pb, token=alice, status=403)
        call("/pages?appId=" + b, token=alice, status=403)
        call("/pages", "POST", {"appId": a, "name": "forbidden"}, alice, 403)
        call("/app/publishApp", "POST", {"id": a}, alice, 403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["manage"], alice, 403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "edit"])
        attachment(service, "", a, status=401)
        private = attachment(service, alice, a)
        attachment(service, bob, a, private, 403)
        attachment(service, bob, b, private, 404)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read"])
        attachment(service, alice, a, status=403)
        service.restart()
        attachment(service, alice, a, private)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", [])
        attachment(service, alice, a, private, 403)
        raw = "/file/script?fileName=panelion-app-attachments/" + a + "/" + private
        call(raw, token=bob, status=403)
        assert service.call(raw, token=admin)[1]["code"] != 0
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "edit"])
        print("PASS: private App attachment upload, read, restart, ownership and revocation")
        assert call(endpoint, token=alice)["enabled"]
        assert call(handlers, token=alice) == call(handlers)
        call(grants, "PUT", ["refresh"], alice, 403)
        call(grants, "PUT", ["navigate"])
        assert [h["name"] for h in call(handlers, token=alice)] == ["navigate"]
        call(grants, "PUT", [" "], status=400)
        assert call(grants) == ["navigate"]
        call("/handlers", token=alice, status=403)
        call("/api/v1/access/apps/" + b + "/handlers", token=alice, status=403)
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
        check_handlers(call, a, b, pa, alice, bob)
        call("/workflow/records", token=alice, status=403)
        call("/workflow/records/latest", token=alice, status=403)
        call("/realtime/stream", token=alice, status=403)
        call("/api/access/apps/" + a + "/grants/alice", "PUT", ["read", "manage"])
        call(handlers, token=alice, status=403)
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


def check_handlers(call, a, b, page, editor, other):
    grants = "/api/v1/access/apps/" + a + "/handler-grants"
    call(grants, "PUT", ["double", "convert", "refresh"])
    call("/api/v1/access/apps/" + b + "/handler-grants", "PUT", ["alternate", "navigate"])

    def names(app, token):
        return {h["name"] for h in call("/api/v1/access/apps/" + app + "/handlers", token=token)}

    assert names(a, editor) == {"double", "refresh"}
    assert names(b, other) == {"alternate", "navigate"}

    def panels(kind):
        return call(f"/panels?type={kind}&view=list&idType=page&id={page}", token=editor)

    slots = panels(0)
    slot = next(p["id"] for p in slots if p["parentCode"] is not None and "_back" not in p["code"])
    bg = next(p["id"] for p in slots if (p.get("extensions") or {}).get("isVirtual"))
    group = call("/widgetGroups", "POST", {"name": "Test"})

    def place(name, container, events):
        cat = call(
            "/widgets/create",
            "POST",
            {
                "name": name,
                "widgetName": name,
                "groupName": "Test",
                "groupId": group["id"],
                "src": "/test.js",
                "propertiesString": "{}",
                "metaString": "{}",
                "eventsString": json.dumps(events),
            },
        )
        return call(
            "/widgets",
            "POST",
            {"widgetId": cat["id"], "panelId": container, "index": 0, "data": {}},
            editor,
        )["id"]

    source = place("Input", slot, {"emits": [{"name": "click"}, {"name": "reload"}]})
    target = place("Scale", bg, {"listens": [{"name": "run", "handlerId": "convert"}]})
    route = {
        "eventName": "click",
        "target": {"appId": a, "pageId": page, "widgetId": source},
        "data": {},
    }
    for denied in ["alternate", "navigate"]:
        call("/app/event", "POST", dict(route, handler=denied), editor, 403)
    catalog = call("/api/v1/access/apps/" + a + "/handlers", token=editor)
    refresh = next(h["id"] for h in catalog if h["name"] == "refresh")
    call("/app/event", "POST", dict(route, eventName="reload", handler=refresh), editor)
    call("/app/event", "POST", dict(route, handler="double"), editor)
    update = {
        "widgetId": target,
        "panelId": bg,
        "index": 0,
        "data": {
            "localInputs": [{"source": source, "port": "run", "mode": "signal", "event": "click"}]
        },
    }
    call("/widgets", "PUT", update, editor)
    call("/app/publishApp", "POST", {"id": a}, editor)

    published = call("/app/event?published=true&appId=" + a + "&pageId=" + page, token=editor)
    assert any(h["handlerId"] == refresh and h["handler"] == "refresh" for h in published)

    def receiver():
        return next(c for p in panels(1) for c in p["components"] if c["id"] == target)

    assert receiver()["localInputs"] and receiver()["inputHandlerIds"] == {"run": "convert"}
    call(grants, "PUT", ["double"])
    assert not receiver()["localInputs"] and not receiver()["inputHandlerIds"]
    call("/widgets", "PUT", update, editor, 403)
    call("/app/publishApp", "POST", {"id": a}, editor, 403)
    call(grants, "PUT", ["convert"])
    assert receiver()["localInputs"]
    call("/app/publishApp", "POST", {"id": a}, editor, 403)
    assert not names(a, editor) and names(b, other) == {"alternate", "navigate"}
    print("PASS: BPMN, built-in and local handlers share the same application grants")


def check_approvals():
    from test_scoped_workflow import agent_calls

    with ServiceFixture(
        {"KANBAN_ACCESS_MODE": "controlled", "KANBAN_PUBLISH_APPROVAL_APPS": "*"}
    ) as service:
        admin = service.login()["access_token"]
        for user in ("alice", "reviewer", "visitor"):
            assert (
                service.call(
                    "/auth/register",
                    "POST",
                    {"userName": user, "passWord": service.password},
                    admin,
                )[0]
                == 200
            )
        alice, reviewer, visitor = [
            service.login(u)["access_token"] for u in ("alice", "reviewer", "visitor")
        ]
        app = agent_calls(service, admin, "create", {"request": "app", "data": {"name": "Review"}})[
            "appId"
        ]

        def grant(user, ops):
            assert (
                service.call("/api/access/apps/" + app + "/grants/" + user, "PUT", ops, admin)[0]
                == 200
            )

        manage = ["read", "edit", "manage"]
        grant("alice", manage + ["publish"])
        grant("reviewer", manage)
        assert service.call("/app/publishApp", "POST", {"id": app}, admin)[0] == 403

        def request(key, previous=None):
            op = "rollback" if previous else "publish"
            args = {
                "app": app,
                "revision": agent_calls(service, alice, "drafts", {"app": app})["revision"],
            }
            if previous:
                args["previous"] = previous
            digest = agent_calls(service, alice, "validate", args)["validationDigest"]
            publish = dict(args, digest=digest, request=key)
            pending = agent_calls(service, alice, op, publish)
            assert pending["status"] == "approval_required" and pending["operation"] == op
            ref = {"app": app, "approval": pending["approvalId"]}
            assert agent_calls(service, reviewer, "approval", ref) == pending
            return publish, dict(ref, revision=args["revision"], digest=digest)

        first, review = request("first")
        agent_calls(service, alice, "approve", review, "403")
        agent_calls(
            service, visitor, "approval", {"app": app, "approval": review["approval"]}, "404"
        )
        agent_calls(service, reviewer, "approve", {**review, "digest": "other"}, "409")
        assert agent_calls(service, reviewer, "reject", review)["status"] == "rejected"
        agent_calls(service, reviewer, "approve", review, "409")
        assert agent_calls(service, alice, "publish", first)["status"] == "rejected"
        first, review = request("second")
        assert agent_calls(service, reviewer, "approve", review)["status"] == "approved"
        grant("reviewer", ["read", "edit"])
        agent_calls(service, alice, "publish", first, "403")
        grant("reviewer", manage)
        service.restart()
        receipt = agent_calls(service, alice, "publish", first)
        assert receipt["publishedRevision"] == 1
        second, review = request("third")
        agent_calls(service, admin, "approve", review)
        agent_calls(
            service,
            alice,
            "page",
            {
                "app": app,
                "revision": second["revision"],
                "request": "page",
                "data": {"name": "Changed"},
            },
        )
        agent_calls(service, alice, "publish", second, "409")
        rollback, review = request("restore", 1)
        assert agent_calls(service, admin, "approve", review)["status"] == "approved"
        assert agent_calls(service, alice, "rollback", rollback)["publishedRevision"] == 2
        print("PASS: approval, rejection, reviewer revocation, stale approval and guarded rollback")


if __name__ == "__main__":
    check_approvals()
    run("shared")
    with ThreadingHTTPServer(("127.0.0.1", 0), Catalog) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            run("controlled", f"http://127.0.0.1:{server.server_port}/catalog")
        finally:
            server.shutdown()
