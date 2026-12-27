"""API, CLI and MCP authoring against an isolated real service and object store."""

import importlib.util
import json
import os
import re
import subprocess
import sys
from service_fixture import ROOT, ServiceFixture

sys.path.insert(0, str(ROOT / "hqit-kanban-cli"))
from kanban_cli.client import KanbanClient


def main():
    with ServiceFixture() as service:
        token = service.login()["access_token"]
        client = KanbanClient(service.base, token)
        env = {
            **os.environ,
            "KANBAN_BASE": service.base,
            "KANBAN_TOKEN": token,
            "KANBAN_CONFIG": str(service.directory / "cli"),
        }
        entry = str(ROOT / "hqit-kanban-cli/kanban")
        spec = importlib.util.spec_from_file_location("demo", ROOT / "examples/create_demo.py")
        demo = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(demo)
        src = demo.upload_script(client)

        def execute(mode, method, path, query=None, data=None):
            if mode == "api":
                return client.api(method, path, query, data)
            if mode == "cli":
                result = subprocess.run(
                    [
                        sys.executable,
                        entry,
                        "api",
                        method,
                        path,
                        "--query",
                        json.dumps(query or {}),
                        "--data",
                        json.dumps(data),
                    ],
                    env=env,
                    capture_output=True,
                    text=True,
                    timeout=30,
                    check=True,
                )
                return json.loads(result.stdout)
            messages = [
                {
                    "jsonrpc": "2.0",
                    "id": 1,
                    "method": "initialize",
                    "params": {"protocolVersion": "2025-03-26"},
                },
                {
                    "jsonrpc": "2.0",
                    "id": 2,
                    "method": "tools/call",
                    "params": {
                        "name": "api",
                        "arguments": {
                            "method": method,
                            "path": path,
                            "query": query or {},
                            "data": data,
                        },
                    },
                },
            ]
            wire = b"".join(
                ("Content-Length: %d\r\n\r\n" % len(raw)).encode() + raw
                for raw in [json.dumps(m).encode() for m in messages]
            )
            result = subprocess.run(
                [sys.executable, entry, "mcp"],
                env=env,
                input=wire,
                capture_output=True,
                timeout=30,
                check=True,
            )
            from io import BytesIO
            from kanban_cli.mcp import _read

            stream = BytesIO(result.stdout)
            assert _read(stream)["result"]["protocolVersion"] == "2025-03-26"
            payload = _read(stream)["result"]
            assert not payload["isError"], payload
            return json.loads(payload["content"][0]["text"])

        for mode in ["api", "cli", "mcp"]:

            def call(method, path, query=None, data=None, mode=mode):
                return execute(mode, method, path, query, data)

            group = call("POST", "/widgetGroups", data={"name": "Authoring " + mode})
            catalog = call(
                "POST",
                "/widgets/create",
                data={
                    "name": "Dashboard " + mode,
                    "widgetName": "DemoDashboard",
                    "groupId": group["id"],
                    "groupName": group["name"],
                    "src": src,
                    "propertiesString": "{}",
                    "eventsString": json.dumps(
                        {
                            "emits": [{"name": "change"}],
                            "listens": [{"name": "in"}, {"name": "change"}],
                        }
                    ),
                    "metaString": json.dumps(
                        {
                            "format": "custom-element",
                            "runtime": "vue2",
                            "tag": "hqit-demo-dashboard",
                        }
                    ),
                },
            )
            app = call(
                "POST",
                "/app",
                data={"name": "Authoring " + mode, "appType": "authoring-test", "stats": {}},
            )
            page = call(
                "POST",
                "/pages",
                data={
                    "appId": app["id"],
                    "name": "Overview",
                    "title": "Overview",
                    "path": "overview",
                    "disabled": False,
                    "styles": {},
                    "options": {},
                    "navcomponent": {},
                },
            )
            panel = client._leaf_panel(page["id"])
            placed = call(
                "POST",
                "/widgets",
                data={"widgetId": catalog["id"], "panelId": panel, "index": 0, "data": {}},
            )
            ids = [group["id"], catalog["id"], app["id"], page["id"], panel, placed["id"]]
            assert len(set(ids)) == len(ids)
            assert all(re.fullmatch(r"[0-9a-f]{32}", value) for value in ids)
            call(
                "PUT",
                "/widgets",
                data={
                    "widgetId": placed["id"],
                    "panelId": panel,
                    "index": 0,
                    "data": {"listenEvent": "authoring.result", "caption": "Initial"},
                },
            )
            call(
                "POST",
                "/app/event",
                data={
                    "eventName": "refresh",
                    "handler": "refresh",
                    "enabled": True,
                    "target": {"appId": app["id"], "pageId": page["id"], "widgetId": placed["id"]},
                    "data": {},
                },
            )
            assert client.events(app["id"], page["id"])
            background = next(
                item["id"]
                for item in client.panels(page["id"])
                if (item.get("extensions") or {}).get("isVirtual")
            )
            target = call(
                "POST",
                "/widgets",
                data={
                    "widgetId": catalog["id"],
                    "panelId": background,
                    "index": 0,
                    "data": {},
                },
            )
            rule = {
                "source": placed["id"],
                "event": "change",
                "port": "in",
                "mode": "value",
                "replay": True,
            }

            def configure(rules, target=target, background=background):
                client.api(
                    "PUT",
                    "/widgets",
                    data={
                        "widgetId": target["id"],
                        "panelId": background,
                        "index": 0,
                        "data": {"localInputs": rules},
                    },
                )

            configure([rule])
            app.update(homeUrl=page["id"])
            call("PUT", "/app", {"appId": app["id"]}, app)
            call("POST", "/app/publishApp", data={"id": app["id"]})

            def published_inputs(page_id=page["id"], widget_id=target["id"]):
                slots = client.api(
                    "GET", "/panels", {"type": "1", "id": page_id, "idType": "page", "view": "list"}
                )
                return next(
                    widget["localInputs"]
                    for slot in slots
                    for widget in slot.get("components", [])
                    if widget["id"] == widget_id
                )

            assert published_inputs() == [rule]
            if mode == "api":
                for invalid in [
                    [dict(rule, source="absent")],
                    [dict(rule, source=target["id"])],
                    [dict(rule, event="unknown")],
                    [dict(rule, port="unknown")],
                    [dict(rule, port="change")],
                    [rule, rule],
                    [dict(rule, mode="signal")],
                    [dict(rule, mode="invalid")],
                    [dict(rule, replay="true")],
                ]:
                    configure(invalid)
                    _, body = service.call("/app/publishApp", "POST", {"id": app["id"]}, token)
                    assert body["code"] == -400, (invalid, body)
                assert published_inputs() == [rule]
                signal = dict(rule, mode="signal", replay=False)
                configure([signal])
                client.publish(app["id"])
                assert published_inputs() == [signal]
                configure([rule])
            app.update(isRelease=True)
            call("PUT", "/app", {"appId": app["id"]}, app)
            released = call(
                "GET", "/app/list", {"type": 0, "isRelease": "true", "name": app["name"]}
            )
            assert any(a["id"] == app["id"] for a in released), (mode, released)
            page.update(title="Updated Overview")
            call("PUT", "/pages", {"pageId": page["id"]}, page)
            call("POST", "/app/publishApp", data={"id": app["id"]})
            pages = call(
                "GET",
                "/pages",
                {"appId": app["id"], "type": 1, "isRemove": "false", "disableSelect": "false"},
            )
            rows = pages if isinstance(pages, list) else pages.get("content", [])
            assert any(p["id"] == page["id"] and p["title"] == "Updated Overview" for p in rows), (
                pages
            )
            print(
                "PASS:",
                mode,
                "create app/page/catalog, place/configure, bind, publish/enable, edit/republish/readback",
                flush=True,
            )
        assert service.call("/app", "POST", {"name": "unauthorized"})[0] == 401
        print("PASS: unauthorized authoring rejected")


if __name__ == "__main__":
    main()
