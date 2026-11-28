"""Real HTTP and raw SSE authorization tests for scoped workflow replies."""

import json
import threading
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from service_fixture import ServiceFixture, free_port


def main():
    captured = []

    class Engine(BaseHTTPRequestHandler):
        def do_POST(self):
            assert self.headers.get("Authorization") == "Bearer test-engine-ingress"
            captured.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            self.send_response(202)
            self.end_headers()

        def log_message(self, *_args):
            pass

    engine = ThreadingHTTPServer(("127.0.0.1", free_port()), Engine)
    thread = threading.Thread(target=engine.serve_forever, daemon=True)
    thread.start()
    try:
        with ServiceFixture(
            {
                "KANBAN_ACCESS_MODE": "controlled",
                "KANBAN_WORKFLOW_START_URL": f"http://127.0.0.1:{engine.server_port}/execute",
                "KANBAN_WORKFLOW_TOKEN": "test-engine-ingress",
            }
        ) as service:
            admin = service.login()["access_token"]

            def call(path, method="GET", body=None, token=admin, status=200):
                actual, data = service.call(path, method, body, token)
                assert actual == status, (path, actual, data)
                if actual == 200 and isinstance(data, dict) and "code" in data:
                    assert data["code"] == 0, (path, data)
                    return data.get("result")
                return data

            for user in ("alice", "bob", "nodered"):
                call("/auth/register", "POST", {"userName": user, "passWord": service.password})
            alice = service.login("alice")["access_token"]
            bob = service.login("bob")["access_token"]
            executor = service.login("nodered")["access_token"]
            group = call("/widgetGroups", "POST", {"name": "routing"})
            catalog = call(
                "/widgets/create",
                "POST",
                {
                    "name": "Probe",
                    "groupId": group["id"],
                    "componentName": "Probe",
                    "src": "/probe.js",
                    "propertiesString": "{}",
                    "metaString": "{}",
                },
            )
            apps, pages, bindings = [], [], []
            for index in range(2):
                app = call("/app", "POST", {"name": "App " + str(index), "stats": {}})
                page = call(
                    "/pages",
                    "POST",
                    {
                        "appId": app["id"],
                        "name": "Page",
                        "styles": {},
                        "options": {},
                        "navcomponent": {},
                    },
                )
                panels = call("/panels?type=0&view=list&idType=page&id=" + page["id"])
                panel = next(
                    p for p in panels if p["parentCode"] is not None and "_back" not in p["code"]
                )
                instance = call(
                    "/widgets",
                    "POST",
                    {
                        "widgetId": catalog["id"],
                        "panelId": panel["id"],
                        "widgetName": "Probe_0",
                        "index": 0,
                        "data": {},
                    },
                )
                binding = call(
                    "/app/event",
                    "POST",
                    {
                        "handler": "double",
                        "eventName": "calculate",
                        "enabled": True,
                        "target": {
                            "appId": app["id"],
                            "pageId": page["id"],
                            "widgetId": instance["id"],
                        },
                        "data": {"outputs": {"calculated": instance["id"]}},
                    },
                )
                call("/app/publishApp", "POST", {"id": app["id"]})
                app.update(isRelease=True, homeUrl=page["id"])
                call("/app?appId=" + app["id"], "PUT", app)
                apps.append(app)
                pages.append(page)
                bindings.append(binding)
            for user, app in (("alice", apps[0]), ("bob", apps[1])):
                call(
                    "/api/access/apps/" + app["id"] + "/grants/" + user, "PUT", ["read", "execute"]
                )

            base = "/api/v2/workflow"

            def subscribe(user, app=0):
                return call(
                    base + "/subscriptions",
                    "POST",
                    {"appId": apps[app]["id"], "pageId": pages[app]["id"]},
                    user,
                )

            call(base + "/targets", token="", status=401)
            call(base + "/targets", token=executor, status=403)
            assert call(base + "/targets", token=alice)["items"] == []
            call(base + "/targets?appId=" + apps[0]["id"], token=alice, status=404)
            call(
                "/api/access/apps/" + apps[0]["id"] + "/grants/alice",
                "PUT",
                ["read", "edit", "execute"],
            )
            available = call(base + "/targets", token=alice)
            assert [row["id"] for row in available["items"]] == [apps[0]["id"]]
            version = available["items"][0]["revision"]
            page_rows = call(
                base + "/targets?appId=" + apps[0]["id"] + "&revision=" + version, token=alice
            )
            assert [row["id"] for row in page_rows["items"]] == [pages[0]["id"]]
            selected = call(
                base
                + "/targets?appId="
                + apps[0]["id"]
                + "&pageId="
                + pages[0]["id"]
                + "&revision="
                + version,
                token=alice,
            )
            assert selected["items"][0]["id"] == bindings[0]["id"]
            assert selected["items"][0]["outputs"][0]["pageId"] == pages[0]["id"]
            call(base + "/targets?appId=" + apps[1]["id"], token=alice, status=404)
            call(
                base + "/targets?appId=" + apps[0]["id"] + "&pageId=" + pages[1]["id"],
                token=alice,
                status=404,
            )
            call(
                base + "/targets?appId=" + apps[0]["id"] + "&revision=999", token=alice, status=409
            )
            call(base + "/targets?limit=101", token=alice, status=400)
            first_page = call(base + "/targets?limit=1")
            second_page = call(base + "/targets?limit=1&cursor=" + first_page["nextCursor"])
            assert len(first_page["items"]) == len(second_page["items"]) == 1
            assert first_page["items"][0]["id"] != second_page["items"][0]["id"]
            call("/api/access/apps/" + apps[0]["id"] + "/grants/alice", "PUT", ["read", "execute"])
            assert call(base + "/targets", token=alice)["items"] == []
            print(
                "PASS: editor discovery filters before pagination, denies service identity, read-only/cross-App/stale references and revoked edit grants",
                flush=True,
            )

            a, other_tab, b = subscribe(alice), subscribe(alice), subscribe(bob, 1)
            call(
                base + "/subscriptions",
                "POST",
                {"appId": apps[0]["id"], "pageId": pages[1]["id"]},
                alice,
                403,
            )

            def start(user, sub, binding=0, request="one", quantity=7):
                return call(
                    base + "/requests",
                    "POST",
                    {
                        "subscriptionId": sub["id"],
                        "bindingId": bindings[binding]["id"],
                        "clientRequestId": request,
                        "data": {"quantity": quantity},
                    },
                    user,
                    202,
                )

            call("/api/access/apps/" + apps[0]["id"] + "/grants/alice", "PUT", ["read"])
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "read-only",
                    "data": {},
                },
                alice,
                403,
            )
            assert not captured
            call("/api/access/apps/" + apps[0]["id"] + "/grants/alice", "PUT", ["read", "execute"])
            first = start(alice, a)
            assert "callbackKey" not in json.dumps(first)
            assert start(alice, a)["executionId"] == first["executionId"] and len(captured) == 1
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "one",
                    "data": {"quantity": 99},
                },
                alice,
                409,
            )
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "forged",
                    "data": {},
                },
                bob,
                403,
            )
            second = start(alice, other_tab, request="two")
            third = start(bob, b, binding=1, request="three")

            def history(user, sub, execution, status=200):
                return call(
                    base + "/executions/" + execution + "/results?subscriptionId=" + sub["id"],
                    token=user,
                    status=status,
                )

            def callback(index, user=executor, key=None, output="calculated", sequence=1):
                payload = captured[index]
                request = urllib.request.Request(
                    service.base + base + "/executions/" + payload["executionId"] + "/results",
                    method="POST",
                    data=json.dumps(
                        {
                            "id": "result-" + str(sequence),
                            "sequence": sequence,
                            "kind": "COMPLETED",
                            "output": output,
                            "json": json.dumps({"value": (index + 1) * 14}),
                        }
                    ).encode(),
                    headers={
                        "Authorization": "Bearer " + user,
                        "Content-Type": "application/json",
                        "X-Panelion-Execution-Key": key or payload["callbackKey"],
                    },
                )
                try:
                    with urllib.request.urlopen(request, timeout=10) as response:
                        return response.status, json.load(response)
                except urllib.error.HTTPError as error:
                    return error.code, error.read()

            stream_request = urllib.request.Request(
                service.base
                + base
                + "/executions/"
                + first["executionId"]
                + "/stream?subscriptionId="
                + a["id"],
                headers={"Authorization": "Bearer " + alice, "Accept": "text/event-stream"},
            )
            with urllib.request.urlopen(stream_request, timeout=10) as stream:
                assert callback(0, user=bob)[0] == 403
                assert callback(0, key=captured[1]["callbackKey"])[0] == 403
                assert callback(0, output="undeclared")[0] == 422
                assert callback(0)[0] == 200
                frames = []
                while True:
                    line = stream.readline().decode()
                    if not line:
                        break
                    if line.startswith("data:"):
                        data = json.loads(line[5:])
                        if "result" in data:
                            frames.append(data)
                assert len(frames) == 1, frames
                assert frames[0]["executionId"] == first["executionId"]
                assert frames[0]["target"]["appId"] == apps[0]["id"]
                assert frames[0]["target"]["pageId"] == pages[0]["id"]
                assert frames[0]["subscriptionId"] == a["id"]
            assert len(history(alice, a, first["executionId"])) == 1
            history(alice, other_tab, first["executionId"], 403)
            history(bob, b, first["executionId"], 403)
            assert history(alice, other_tab, second["executionId"]) == []
            assert history(bob, b, third["executionId"]) == []
            assert callback(0)[0] == 200
            assert len(history(alice, a, first["executionId"])) == 1
            assert callback(0, sequence=2)[0] == 409
            # Database restart preserves results and subscriptions without replaying engine starts.
            service.restart()
            assert len(history(alice, a, first["executionId"])) == 1
            assert len(captured) == 3
            call("/api/access/apps/" + apps[0]["id"] + "/grants/alice", "PUT", [])
            history(alice, a, first["executionId"], 403)
            assert callback(1)[0] == 403
            call("/auth/logout", "POST", token=bob)
            assert callback(2)[0] == 403
            print(
                "PASS: raw SSE exact-target delivery; user/tab/App isolation; forged/duplicate/late callbacks; request idempotency; restart, revocation and logout",
                flush=True,
            )
    finally:
        engine.shutdown()
        engine.server_close()
        thread.join(timeout=5)


if __name__ == "__main__":
    main()
