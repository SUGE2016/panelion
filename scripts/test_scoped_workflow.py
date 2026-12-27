"""Real HTTP and raw SSE authorization tests for scoped workflow replies."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import os
import subprocess
import sys
import sqlite3
import time
import urllib.parse
import uuid
import threading
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from service_fixture import ROOT, ServiceFixture, free_port


def agent_calls(service, token, operation, args, error=None):
    """Run both named transports as independent clients with the same service session."""
    env = {
        **os.environ,
        "KANBAN_BASE": service.base,
        "KANBAN_TOKEN": token,
        "KANBAN_CONFIG": str(service.directory / "agent"),
    }
    entry = [sys.executable, str(ROOT / "hqit-kanban-cli/kanban")]
    cli_args = []
    for key, value in args.items():
        cli_args.extend(["--" + key, value if isinstance(value, str) else json.dumps(value)])
    cli = subprocess.run(
        [*entry, "workflow", operation, *cli_args], env=env, capture_output=True, timeout=15
    )
    request = {
        "jsonrpc": "2.0",
        "id": 1,
        "method": "tools/call",
        "params": {"name": "workflow_" + operation, "arguments": args},
    }
    raw = subprocess.check_output(
        [*entry, "mcp"], env=env, timeout=15, input=(json.dumps(request) + "\n").encode()
    )
    result = json.loads(raw.split(b"\r\n\r\n", 1)[1])["result"]
    text = result["content"][0]["text"]
    if error:
        assert cli.returncode == 1 and result["isError"]
        assert error in text and error in cli.stderr.decode()
        return
    assert cli.returncode == 0 and not result["isError"], operation
    assert json.loads(cli.stdout) == json.loads(text), operation
    return json.loads(text)


def preview_server(handler_id, previews, redirect_port):
    class Sandbox(BaseHTTPRequestHandler):
        def do_POST(self):
            assert self.headers.get("Authorization") == "Bearer preview-only"
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            assert (
                set(body) == {"handlerId", "data", "revision"} and body["handlerId"] == handler_id
            )
            previews.append(body)
            quantity = body.pop("data")["quantity"]
            if quantity == 9:
                self.send_response(307)
                self.send_header("Location", f"http://127.0.0.1:{redirect_port}/redirected")
                self.end_headers()
                return
            if quantity == 10:
                body["revision"] = "other"
            self.send_response(200)
            self.end_headers()
            body["outputs"] = {"calculated": {"value": quantity * 2 if quantity != 8 else -1}}
            self.wfile.write(json.dumps(body).encode())

        def log_message(self, *_args):
            pass

    sandbox = ThreadingHTTPServer(("127.0.0.1", free_port()), Sandbox)
    threading.Thread(target=sandbox.serve_forever, daemon=True).start()
    return sandbox


def main(database_options=None):
    captured = []
    acknowledgement = [202, b""]
    proofs = []
    mismatched = [False]
    tab = {"id": "double", "type": "tab", "label": "Double"}
    handler_id = "bd8ededa-312b-48d3-9895-bbf526096220"
    tab["info"] = json.dumps({"kanban": {"namespace": "math", "handlerId": handler_id}})
    flows = [tab]
    manifests = []
    deployed = ["sha256:" + "a" * 64]
    reject_dispatch = [False]
    redirect_manifest = [False]
    leaked = []

    waiting = threading.Event()
    release = threading.Event()
    pause = []

    def pause_first(phase):
        # Only the first matching engine call pauses. Other requests must proceed.
        if pause and pause[0] == phase:
            pause.pop()
            waiting.set()
            release.wait(9)

    class Engine(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path == "/flows":
                self.send_response(200)
                self.end_headers()
                self.wfile.write(json.dumps(flows).encode())
                return
            if self.path.startswith("/execute/status?"):
                assert self.headers.get("Authorization") == "Bearer test-engine-ingress"
                params = urllib.parse.parse_qs(urllib.parse.urlsplit(self.path).query)
                proof = next(
                    item for item in captured if item["executionId"] == params["executionId"][0]
                )
                assert proof["handler"] == params["handler"][0]
                proofs.append(proof["executionId"])
                self.send_response(200)
                self.end_headers()
                self.wfile.write(
                    json.dumps(
                        {
                            "accepted": True,
                            "handler": proof["handler"],
                            "executionId": proof["executionId"],
                            "requestId": "different" if mismatched[0] else proof["requestId"],
                        }
                    ).encode()
                )
                return
            manifests.append(self.path)
            pause_first("manifest")
            if self.path == "/redirected":
                leaked.append(True)
            if redirect_manifest[0] and self.path != "/redirected":
                self.send_response(302)
                self.send_header("Location", "/redirected")
                self.end_headers()
                return
            assert self.headers.get("Authorization") == "Bearer test-engine-ingress"
            self.send_response(200)
            self.end_headers()
            self.wfile.write(json.dumps({"revision": deployed[0]}).encode())

        def do_POST(self):
            if reject_dispatch[0]:
                self.send_response(409)
                self.end_headers()
                return
            assert self.headers.get("Authorization") == "Bearer test-engine-ingress"
            captured.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            pause_first("dispatch")
            self.send_response(acknowledgement[0])
            self.end_headers()
            self.wfile.write(acknowledgement[1])

        def log_message(self, *_args):
            pass

    previews = []

    engine = ThreadingHTTPServer(("127.0.0.1", free_port()), Engine)
    sandbox = preview_server(handler_id, previews, engine.server_port)
    thread = threading.Thread(target=engine.serve_forever, daemon=True)
    thread.start()
    try:
        previous = os.environ.get("KANBAN_PREVIOUS_SERVICE_JAR") if database_options else None
        with ServiceFixture(
            {
                **(database_options or {}),
                "KANBAN_ACCESS_MODE": "controlled",
                "KANBAN_PREVIEW_URL": f"http://127.0.0.1:{sandbox.server_port}/preview",
                "KANBAN_PREVIEW_TOKEN": "preview-only",
                "KANBAN_PREVIEW_HANDLER": handler_id,
                "KANBAN_WORKFLOW_TYPE": "nodered",
                "KANBAN_WORKFLOW_BASE_URL": f"http://127.0.0.1:{engine.server_port}",
                "KANBAN_WORKFLOW_START_URL": f"http://127.0.0.1:{engine.server_port}/execute",
                "KANBAN_WORKFLOW_TOKEN": "test-engine-ingress",
            },
            jar=previous,
        ) as service:
            if previous:
                service.restart(jar=os.environ["KANBAN_TEST_JAR"])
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
                    "eventsString": json.dumps(
                        {
                            "emits": [
                                "calculate",
                                {"name": "unused", "schema": {"type": "string"}},
                            ],
                            "listens": [{"name": "calculated"}],
                        }
                    ),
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
                if index == 0:
                    sibling = call(
                        "/pages",
                        "POST",
                        {
                            "appId": app["id"],
                            "name": "Sibling",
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
                ref = "double" if index else handler_id
                access = "/api/v1/access/apps/" + app["id"]
                call(access + "/handler-grants", "PUT", [ref])
                descriptor = call(access + "/handlers")[0]
                assert (
                    descriptor["id"] == handler_id and descriptor["qualifiedName"] == "math.double"
                )
                binding = call(
                    "/app/event",
                    "POST",
                    {
                        "handler": ref,
                        "eventName": "calculate",
                        "enabled": True,
                        "target": {
                            "appId": app["id"],
                            "pageId": page["id"],
                            "widgetId": instance["id"],
                        },
                        "data": {
                            "outputs": {"calculated": instance["id"]},
                            "workflowRevision": deployed[0],
                            "inputSchema": {
                                "type": "object",
                                "properties": {
                                    "quantity": {"type": "integer", "minimum": 1, "maximum": 100}
                                },
                                "required": ["quantity"],
                                "additionalProperties": False,
                            },
                            "outputSchemas": {
                                "calculated": {
                                    "type": "object",
                                    "properties": {"value": {"type": "integer", "minimum": 0}},
                                    "required": ["value"],
                                    "additionalProperties": False,
                                }
                            },
                        },
                    },
                )
                if index == 0:
                    # Migrate one draft to catalog schemas. Keep the other binding in the old format.
                    config = binding["data"]
                    tab["inputSchema"] = config.pop("inputSchema")
                    tab["outputSchemas"] = config.pop("outputSchemas")
                    entry = call(access + "/handlers")[0]
                    assert entry["inputs"] == ["quantity"] and entry["outputs"] == ["calculated"]
                    assert entry["inputSchema"] == tab["inputSchema"]
                    for bad in ({}, {"quantity": "outside-this-page"}):
                        config["inputs"] = bad
                        call("/app/event", "POST", binding)
                        call("/app/publishApp", "POST", {"id": app["id"]}, status=422)
                    config["inputs"] = {"quantity": instance["id"]}
                    for bad in ({"other": instance["id"]}, {"calculated": "outside-this-page"}):
                        config["outputs"] = bad
                        call("/app/event", "POST", binding)
                        call("/app/publishApp", "POST", {"id": app["id"]}, status=422)
                    config["outputs"] = {"calculated": instance["id"]}
                    call("/app/event", "POST", binding)
                else:
                    tab.pop("inputSchema")
                    tab.pop("outputSchemas")
                call("/app/publishApp", "POST", {"id": app["id"]})
                if index == 0:
                    path = "/app/event?appId=" + app["id"] + "&pageId=" + page["id"]
                    assert "inputSchema" not in call(path)[0]["data"]
                    frozen = call(path + "&published=true")[0]["data"]
                    assert frozen["outputSchemas"] == tab["outputSchemas"]
                    assert frozen["inputSchema"] == tab["inputSchema"]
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
            tab.update(inputSchema=frozen["inputSchema"], outputSchemas=frozen["outputSchemas"])
            draft_path = base + "/drafts?app-id=" + apps[0]["id"] + "&page-id=" + pages[0]["id"]
            call(draft_path, token=bob, status=404)
            call(draft_path, token=executor, status=403)
            assert [x["id"] for x in call(base + "/drafts?limit=1", token=alice)["items"]] == [
                apps[0]["id"]
            ]
            draft = call(draft_path, token=alice)
            revision = draft["revision"]
            assert call(draft_path + "&cursor=1", token=alice)["items"] == []
            call(draft_path + "&revision=old", token=alice, status=409)
            call(
                base + "/drafts?app-id=" + apps[0]["id"] + "&page-id=" + pages[1]["id"],
                token=alice,
                status=404,
            )
            source = draft["items"][0]
            assert source["emits"] == [
                {"name": "calculate", "bound": True, "bindings": [bindings[0]["id"]]},
                {"name": "unused", "bound": False, "bindings": [], "schema": {"type": "string"}},
            ]
            assert source["listens"] == [{"name": "calculated"}]
            scope = {"app": apps[0]["id"], "page": pages[0]["id"], "revision": revision}
            assert agent_calls(service, alice, "drafts", scope) == draft
            trial = {
                "appId": scope["app"],
                "pageId": scope["page"],
                "bindingId": bindings[0]["id"],
                "expectedRevision": revision,
                "data": {"quantity": 7},
            }

            def preview(status=200, token=alice, **patch):
                return call(base + "/previews", "POST", {**trial, **patch}, token, status)

            preview(400, callbackUrl="forbidden")
            preview(404, token=bob)
            preview(403, token=executor)
            preview(409, expectedRevision="old")
            preview(404, bindingId=bindings[1]["id"])
            preview(422, data={"quantity": 0})
            assert not previews
            result = preview()
            assert result["outputs"] == {"calculated": {"value": 14}} and result["targets"] == {
                "calculated": source["id"]
            }
            assert (
                agent_calls(
                    service,
                    alice,
                    "preview",
                    {**scope, "binding": trial["bindingId"], "data": trial["data"]},
                )
                == result
            )
            preview(422, data={"quantity": 8})
            preview(502, data={"quantity": 9})
            preview(409, data={"quantity": 10})
            assert not captured and not manifests and not leaked
            print("PASS: draft discovery and isolated preview via API/CLI/MCP", flush=True)
            app_id = scope["app"]
            grants = "/api/access/apps/" + app_id + "/grants/alice"

            def release_args(previous=None):
                args = {"app": app_id, "revision": call(draft_path, token=alice)["revision"]}
                if previous is not None:
                    args["previous"] = previous
                validation = agent_calls(service, alice, "validate", args)
                return {**args, "digest": validation["validationDigest"]}

            call(
                base + "/validations",
                "POST",
                {"appId": app_id, "expectedRevision": revision, "publish": True},
                alice,
                400,
            )
            first_args = {**release_args(), "request": "release-1"}
            agent_calls(service, alice, "publish", first_args, "403")
            call(grants, "PUT", ["read", "edit", "execute", "publish"])
            agent_calls(service, alice, "publish", {**first_args, "digest": "invalid"}, "409")
            tab["inputSchema"]["properties"]["quantity"]["minimum"] = 2
            agent_calls(service, alice, "publish", first_args, "409")
            tab["inputSchema"]["properties"]["quantity"]["minimum"] = 1
            # Revoking the handler during remote validation must also prevent publication.
            handler_grants = "/api/v1/access/apps/" + app_id + "/handler-grants"
            command = {
                "appId": app_id,
                "expectedRevision": first_args["revision"],
                "validationDigest": first_args["digest"],
                "idempotencyKey": first_args["request"],
            }
            with ThreadPoolExecutor(max_workers=1) as pool:
                pause.append("manifest")
                pending_release = pool.submit(call, base + "/releases", "POST", command, alice, 403)
                try:
                    assert waiting.wait(5)
                    call(handler_grants, "PUT", [])
                finally:
                    release.set()
                pending_release.result(timeout=6)
            call(handler_grants, "PUT", [handler_id])
            initial = agent_calls(service, alice, "publish", first_args)
            previous = initial["publishedRevision"]
            assert previous == int(draft["publishedRevision"]) + 1
            agent_calls(service, alice, "publish", {**first_args, "digest": "other"}, "409")
            agent_calls(service, alice, "publish", {**first_args, "request": "new"}, "409")
            # Only the draft points at deployment B until a successful publication.
            original_revision = deployed[0]
            changed = json.loads(json.dumps(bindings[0]))
            changed["data"]["workflowRevision"] = "sha256:" + "b" * 64
            with ThreadPoolExecutor(max_workers=1) as pool:
                waiting.clear()
                release.clear()
                pending_args = release_args()
                command.update(
                    expectedRevision=pending_args["revision"],
                    validationDigest=pending_args["digest"],
                    idempotencyKey="stale",
                )
                pause.append("manifest")
                pending_release = pool.submit(call, base + "/releases", "POST", command, alice, 409)
                try:
                    assert waiting.wait(5)
                    call("/app/event", "POST", changed)
                finally:
                    release.set()
                pending_release.result(timeout=6)
            published_path = (
                "/app/event?published=true&appId=" + app_id + "&pageId=" + scope["page"]
            )
            assert call(published_path)[0]["data"]["workflowRevision"] == original_revision
            current = call(draft_path, token=alice)["revision"]
            agent_calls(service, alice, "validate", {"app": app_id, "revision": current}, "409")
            deployed[0] = changed["data"]["workflowRevision"]
            second = agent_calls(
                service, alice, "publish", {**release_args(), "request": "release-2"}
            )
            assert second["publishedRevision"] == previous + 1
            assert call(published_path)[0]["data"]["workflowRevision"] == deployed[0]
            current = call(draft_path, token=alice)["revision"]
            agent_calls(
                service,
                alice,
                "validate",
                {"app": app_id, "revision": current, "previous": previous},
                "409",
            )
            deployed[0] = original_revision
            revert_args = {**release_args(previous), "request": "restore-1"}
            restored = agent_calls(service, alice, "rollback", revert_args)
            assert restored["publishedRevision"] == previous + 2
            assert call(published_path)[0]["data"]["workflowRevision"] == original_revision
            assert (
                call(published_path.replace("published=true", "published=false"))[0]["data"][
                    "workflowRevision"
                ]
                == changed["data"]["workflowRevision"]
            )
            releases = agent_calls(service, alice, "releases", {"app": app_id})
            assert (
                len(releases) == 3
                and releases[0]["restoredFrom"] == previous
                and "snapshot" not in str(releases)
            )
            call("/app/event", "POST", bindings[0])
            manifests.clear()
            assert not captured
            print(
                "PASS: validated publish, deployment drift, idempotent rollback preserving draft",
                flush=True,
            )
            tab.pop("inputSchema")
            tab.pop("outputSchemas")
            available = call(base + "/targets", token=alice)
            assert [row["id"] for row in available["items"]] == [apps[0]["id"]]
            version = available["items"][0]["revision"]
            page_rows = call(
                base + "/targets?appId=" + apps[0]["id"] + "&revision=" + version, token=alice
            )
            assert {row["id"] for row in page_rows["items"]} == {pages[0]["id"], sibling["id"]}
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
            assert (
                agent_calls(
                    service,
                    alice,
                    "targets",
                    {"app": apps[0]["id"], "page": pages[0]["id"], "revision": str(version)},
                )
                == selected
            )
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
            other_page = call(
                base + "/subscriptions",
                "POST",
                {"appId": apps[0]["id"], "pageId": sibling["id"]},
                alice,
            )
            call(
                base + "/subscriptions",
                "POST",
                {"appId": apps[0]["id"], "pageId": pages[1]["id"]},
                alice,
                403,
            )

            def start(user, sub, binding=0, request="one", quantity=7, status=202):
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
                    status,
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
            start(alice, other_page, request="wrong-page", status=403)
            targets = base + "/targets?appId=" + apps[0]["id"] + "&pageId=" + pages[0]["id"]
            published = call(targets)
            start(alice, a, status=409)
            tab.update(inputSchema=frozen["inputSchema"], outputSchemas=frozen["outputSchemas"])
            tab["inputSchema"]["properties"]["quantity"]["minimum"] = 8
            start(alice, a, status=409)
            tab["inputSchema"]["properties"]["quantity"]["minimum"] = 1
            assert not manifests and not captured
            for entries, status in (([], 404), ([tab, tab], 409)):
                flows[:] = entries
                call("/app/publishApp", "POST", {"id": apps[0]["id"]}, status=status)
                start(alice, a, status=status)
                assert not manifests and not captured
            flows[:] = [tab]
            assert call(targets) == published
            assert published["items"][0]["handler"] == "double"
            assert published["items"][0]["handlerId"] == handler_id
            print("PASS: missing or duplicate handlers preserve release and prevent dispatch")
            for invalid in ({}, {"quantity": "7"}, {"quantity": 0}, {"quantity": 7, "extra": 1}):
                call(
                    base + "/requests",
                    "POST",
                    {
                        "subscriptionId": a["id"],
                        "bindingId": bindings[0]["id"],
                        "clientRequestId": "invalid-input",
                        "data": invalid,
                    },
                    alice,
                    422,
                )
            assert not captured
            deployed[0] = "sha256:" + "b" * 64
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "drift",
                    "data": {"quantity": 7},
                },
                alice,
                409,
            )
            assert not captured
            deployed[0] = "sha256:" + "a" * 64
            print("PASS: invalid inputs and deployment drift rejected before execution", flush=True)
            redirect_manifest[0] = True
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "redirect",
                    "data": {"quantity": 7},
                },
                alice,
                503,
            )
            assert not leaked and not captured
            redirect_manifest[0] = False
            reject_dispatch[0] = True
            for _ in range(2):
                call(
                    base + "/requests",
                    "POST",
                    {
                        "subscriptionId": a["id"],
                        "bindingId": bindings[0]["id"],
                        "clientRequestId": "race",
                        "data": {"quantity": 7},
                    },
                    alice,
                    409,
                )
            assert not captured
            reject_dispatch[0] = False
            print(
                "PASS: manifest redirects rejected; deploy race and duplicate rejected request stay rejected",
                flush=True,
            )
            other = {"id": "other", "type": "tab", "namespace": "vision", "handlerName": "double"}
            flows.append(other)
            grant_path = "/api/v1/access/apps/" + apps[1]["id"] + "/handler-grants"
            assert not call("/api/v1/access/apps/" + apps[1]["id"] + "/handlers")
            start(bob, b, binding=1, status=409)
            call(grant_path, "PUT", ["math.double", "vision.double"])
            options = call("/api/v1/access/apps/" + apps[1]["id"] + "/handlers")
            assert {h["qualifiedName"] for h in options} == {"math.double", "vision.double"}
            assert len({h["id"] for h in options}) == 2
            assert all("double" not in h["aliases"] for h in options)
            call("/app/publishApp", "POST", {"id": apps[1]["id"]}, status=409)
            print("PASS: two namespaces coexist, ambiguous legacy grants and bindings fail closed")
            first = start(alice, a)
            duplicate = agent_calls(
                service,
                alice,
                "start",
                {
                    "subscription": a["id"],
                    "binding": bindings[0]["id"],
                    "request": "one",
                    "data": {"quantity": 7},
                },
            )
            assert duplicate["executionId"] == first["executionId"] and len(captured) == 1
            assert captured[0]["handler"] == "double"
            call(grant_path, "PUT", ["double"])
            assert "callbackKey" not in json.dumps(first)
            flows.clear()
            assert start(alice, a)["executionId"] == first["executionId"] and len(captured) == 1
            flows.append(tab)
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

            def callback(
                index, user=executor, key=None, output="calculated", sequence=1, value=None
            ):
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
                            "json": json.dumps(
                                {"value": (index + 1) * 14} if value is None else value
                            ),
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
                for invalid in ({"value": "14"}, {"value": -1}, {"value": 14, "extra": True}):
                    assert callback(0, value=invalid)[0] == 422
                assert history(alice, a, first["executionId"]) == []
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
            # Replay the exact same execution across a sibling page, another tab and another user.
            for subject, sub in ((alice, other_page), (alice, other_tab), (bob, b)):
                history(subject, sub, first["executionId"], 403)
                replay = urllib.request.Request(
                    stream_request.full_url.replace(a["id"], sub["id"]),
                    headers={
                        "Authorization": "Bearer " + subject,
                        "Last-Event-ID": "0",
                        "Accept": "text/event-stream",
                    },
                )
                try:
                    with urllib.request.urlopen(replay, timeout=5):
                        raise AssertionError("Wrong subscription accepted by SSE")
                except urllib.error.HTTPError as error:
                    assert error.code == 403 and json.load(error) == {"errorCode": "FORBIDDEN"}, (
                        error.code
                    )
            stream_request.add_header("Last-Event-ID", "invalid")
            try:
                with urllib.request.urlopen(stream_request, timeout=5):
                    raise AssertionError("Invalid SSE cursor accepted")
            except urllib.error.HTTPError as error:
                assert error.code == 400 and json.load(error) == {"errorCode": "INVALID_REQUEST"}, (
                    error.code
                )
            stream_request.add_header("Last-Event-ID", "999")
            try:
                with urllib.request.urlopen(stream_request, timeout=5):
                    raise AssertionError("Unknown replay cursor accepted")
            except urllib.error.HTTPError as error:
                assert error.code == 409 and json.load(error) == {"errorCode": "RESYNC_REQUIRED"}, (
                    error.code
                )
            assert (
                call(
                    base
                    + "/executions/"
                    + first["executionId"]
                    + "/results?subscriptionId="
                    + a["id"]
                    + "&after=999",
                    token=alice,
                    status=409,
                )["errorCode"]
                == "RESYNC_REQUIRED"
            )
            stream_request.add_header("Last-Event-ID", "0")
            with urllib.request.urlopen(stream_request, timeout=5) as replay:
                lines = [json.loads(line[5:]) for line in replay if line.startswith(b"data:")]
                assert [row for row in lines if "result" in row] == frames
            assert history(alice, other_tab, second["executionId"]) == []
            assert history(bob, b, third["executionId"]) == []
            assert callback(0)[0] == 200
            assert len(history(alice, a, first["executionId"])) == 1
            assert callback(0, sequence=2)[0] == 409
            grants = "/api/v1/access/apps/" + apps[0]["id"] + "/handler-grants"
            call(grants, "PUT", [])
            call(
                base + "/requests",
                "POST",
                {
                    "subscriptionId": a["id"],
                    "bindingId": bindings[0]["id"],
                    "clientRequestId": "revoked",
                    "data": {"quantity": 7},
                },
                alice,
                403,
            )
            assert len(captured) == 3
            # Existing records remain subject to the independent read grant.
            assert len(history(alice, a, first["executionId"])) == 1
            assert callback(1)[0] == 403
            call("/app/publishApp", "POST", {"id": apps[0]["id"]}, status=403)
            assert not call(
                "/app/event?published=true&appId=" + apps[0]["id"] + "&pageId=" + pages[0]["id"]
            )
            call(grants, "PUT", ["double"])
            print(
                "PASS: handler revocation denies publish, start and callback, retains authorized history",
                flush=True,
            )
            # Invalid draft schema cannot replace a valid published snapshot.
            old_targets = call(
                base + "/targets?appId=" + apps[0]["id"] + "&pageId=" + pages[0]["id"]
            )
            draft = call("/app/event?appId=" + apps[0]["id"] + "&pageId=" + pages[0]["id"])[0]
            draft["data"]["inputSchema"] = {
                "type": "object",
                "$ref": "https://invalid.example/schema",
            }
            call("/app/event", "POST", draft)
            call("/app/publishApp", "POST", {"id": apps[0]["id"]}, status=422)
            legacy = call("/app/event?appId=" + apps[1]["id"] + "&pageId=" + pages[1]["id"])[0]
            legacy["data"]["inputSchema"] = draft["data"]["inputSchema"]
            tab.pop("inputSchema")
            tab.pop("outputSchemas")
            call("/app/event", "POST", legacy)
            status, failed = service.call("/app/publishApp", "POST", {"id": apps[1]["id"]}, admin)
            assert status == 200 and failed["code"] != 0, (status, failed)
            tab.update(inputSchema=frozen["inputSchema"], outputSchemas=frozen["outputSchemas"])
            assert (
                call(base + "/targets?appId=" + apps[0]["id"] + "&pageId=" + pages[0]["id"])
                == old_targets
            )
            print(
                "PASS: invalid output rejected without persistence; invalid Schema publish preserves prior snapshot",
                flush=True,
            )

            def endpoint(receipt):
                return base + "/executions/" + receipt["executionId"]

            def status_of(receipt):
                return call(endpoint(receipt) + "?subscription-id=" + a["id"], token=alice)

            def cancel(receipt, delivery=True, user=alice, subscription=a, status=200):
                return call(
                    endpoint(receipt) + "/cancellations",
                    "POST",
                    {"subscriptionId": subscription["id"], "deliveryOnly": delivery},
                    user,
                    status,
                )

            def verify(receipt, user=alice, status=200):
                return call(
                    endpoint(receipt) + "/verifications?subscription-id=" + a["id"],
                    "POST",
                    {},
                    user,
                    status,
                )

            lookup = base + "/requests?subscription-id=" + a["id"] + "&client-request-id="
            assert call(lookup + "one", token=alice)["executionId"] == first["executionId"]
            call(lookup + "absent", token=alice, status=404)
            call(lookup + "one", token=bob, status=403)
            original = {"subscription": a["id"], "request": "one"}
            assert agent_calls(service, alice, "lookup", original) == status_of(first)
            agent_calls(service, bob, "lookup", original, "403")
            execution = {"subscription": a["id"], "execution": first["executionId"]}
            assert agent_calls(service, alice, "status", execution) == status_of(first)
            assert agent_calls(service, alice, "results", execution) == history(
                alice, a, first["executionId"]
            )
            print(
                "PASS: API, CLI and MCP agree on target, one dispatch, status, results and denial"
            )
            cancel(first, status=403)  # Its original UUID grant is still revoked.
            call(grants, "PUT", [handler_id])
            cancel(first, status=409)
            pending = start(alice, a, request="stop")
            cancel(pending, user=bob, status=403)
            cancel(pending, subscription=other_tab, status=403)
            assert (
                cancel(pending, delivery=False, status=409)["errorCode"]
                == "CANCELLATION_UNSUPPORTED"
            )
            agent_calls(
                service,
                alice,
                "cancel",
                {"subscription": a["id"], "execution": pending["executionId"]},
                "CANCELLATION_UNSUPPORTED",
            )
            assert status_of(pending)["cancellation"] == "NONE"
            active_stream = urllib.request.Request(
                service.base + endpoint(pending) + "/stream?subscriptionId=" + a["id"],
                headers={"Authorization": "Bearer " + alice, "Accept": "text/event-stream"},
            )
            with urllib.request.urlopen(active_stream, timeout=10) as stream:
                stopped = cancel(pending)
                assert b'"result"' not in stream.read()
            assert (
                stopped["cancellation"] == "DELIVERY_STOPPED" and stopped["outcome"] != "CANCELLED"
            )
            assert cancel(pending) == stopped
            assert callback(3, value={"value": 14})[0] == 409
            assert not history(alice, a, pending["executionId"])
            call(endpoint(pending) + "/stream?subscriptionId=" + a["id"], token=alice, status=409)

            if database_options:
                service.restart()
                assert call(base + "/releases?app-id=" + app_id) == releases
                assert status_of(first)["outcome"] == "COMPLETED"
                assert status_of(pending)["cancellation"] == "DELIVERY_STOPPED"
                assert len(captured) == 4
                print(
                    "PASS: isolated server database, persisted completion and cancellation after restart"
                )
                return

            # Capture both crash boundaries in the existing isolated SQLite fixture. No live
            # request is replaced: these IDs represent new intents at the last committed state.
            service.stop_service()
            with sqlite3.connect(service.directory / "test.db") as db:
                template, engine_identity, destination = db.execute(
                    "SELECT e.context_json,e.engine_identity,c.destination FROM workflow_reply_execution e "
                    "JOIN workflow_control c ON e.execution_id=c.execution_id WHERE e.execution_id=?",
                    (first["executionId"],),
                ).fetchone()

                def interrupted(state, key, payload=None, due=0):
                    context = json.loads(template)
                    execution = str(uuid.uuid4())
                    context.update(requestId=key, executionId=execution)
                    db.execute(
                        "INSERT INTO workflow_reply_execution VALUES(?,?,?,?,?,0)",
                        (execution, key, json.dumps(context), "pending", engine_identity),
                    )
                    db.execute("INSERT INTO workflow_dispatch VALUES(?,?)", (execution, state))
                    db.execute(
                        "INSERT INTO workflow_control VALUES(?,?,0,'NONE')",
                        (execution, destination),
                    )
                    if payload:
                        db.execute(
                            "INSERT INTO workflow_pending VALUES(?,?,?)",
                            (execution, due, json.dumps(payload, separators=(",", ":"))),
                        )
                    return context

                queued = interrupted("queued", "queued", {"quantity": 7})
                unsent = interrupted(
                    "queued", "cancel-queued", {"quantity": 7}, int(time.time() * 1000) + 300000
                )
                corrupt = interrupted("queued", "corrupt", {"quantity": 9})
                moved = interrupted("queued", "moved", {"quantity": 7})
                db.execute(
                    "UPDATE workflow_control SET destination='replaced' WHERE execution_id=?",
                    (moved["executionId"],),
                )
                uncertain = interrupted("dispatching", "unknown")
            service.restart()
            assert call(base + "/releases?app-id=" + app_id) == releases
            assert len(history(alice, a, first["executionId"])) == 1
            restored = call(
                base + "/executions/" + first["executionId"] + "?subscription-id=" + a["id"],
                token=alice,
            )
            assert restored["outcome"] == "COMPLETED" and restored["sequence"] == 1
            assert status_of(pending)["cancellation"] == "DELIVERY_STOPPED"
            assert cancel(unsent, delivery=False)["outcome"] == "CANCELLED"
            assert cancel(unsent, delivery=False)["dispatch"] == "not_sent"
            assert status_of(uncertain)["dispatch"] == "unknown"
            for _ in range(120):
                if (
                    status_of(queued)["dispatch"] == "accepted"
                    and status_of(corrupt)["dispatch"] == "rejected"
                    and status_of(moved)["dispatch"] == "rejected"
                ):
                    break
                time.sleep(0.1)
            else:
                raise AssertionError("Queue did not settle after restart")
            assert len(captured) == 5, len(captured)
            assert captured[4]["executionId"] == queued["executionId"]
            assert callback(4, value={"value": 14})[0] == 200
            assert status_of(queued)["outcome"] == "COMPLETED"
            with sqlite3.connect(service.directory / "test.db") as db:
                assert db.execute("SELECT count(*) FROM workflow_pending").fetchone()[0] == 0
            print(
                "PASS: authorized cancellation, stopped streams and restart of unclaimed work only",
                flush=True,
            )

            # Exercise both HTTP calls. An in-flight duplicate must reuse the same execution,
            # even when two requests race between the initial lookup and registration.
            with ThreadPoolExecutor(max_workers=2) as pool:
                for phase in ("manifest", "dispatch"):
                    before = len(captured)
                    waiting.clear()
                    release.clear()
                    pause.append(phase)
                    slow = pool.submit(start, alice, a, 0, phase)
                    try:
                        assert waiting.wait(5), phase
                        fast = pool.submit(start, bob, b, 1, "other-" + phase)
                        assert fast.result(timeout=4)["state"] == "accepted"
                        duplicate = pool.submit(start, alice, a, 0, phase).result(timeout=4)
                        assert duplicate["state"] == (
                            "accepted" if phase == "manifest" else "dispatching"
                        )
                        assert not slow.done()
                    finally:
                        release.set()
                    original = slow.result(timeout=5)
                    assert original["state"] == "accepted"
                    assert duplicate["executionId"] == original["executionId"]
                    assert len(captured) == before + 2
            print(
                "PASS: slow manifest and dispatch isolated, concurrent duplicates dispatched once",
                flush=True,
            )
            # The engine may have acted even when the response is incomplete or unverifiable.
            for code, payload in [
                (200, b"OK"),
                (202, b'{"accepted":false}'),
                (202, b"x" * 4097),
                (503, b""),
            ]:
                acknowledgement[:] = [code, payload]
                before = len(captured)
                key = "uncertain-" + str(before)
                receipt = start(alice, a, request=key)
                assert receipt["state"] == "unknown"
                assert start(alice, a, request=key) == receipt and len(captured) == before + 1
                status_url = (
                    base + "/executions/" + receipt["executionId"] + "?subscription-id=" + a["id"]
                )
                state = call(status_url, token=alice)
                assert state["dispatch"] == "unknown" and state["outcome"] == "PENDING"
                assert "callbackKey" not in state
                if code == 200:
                    verify(receipt, bob, 403)
                    assert not proofs
                    mismatched[0] = True
                    assert verify(receipt)["dispatch"] == "unknown"
                    mismatched[0] = False
                    assert verify(receipt)["dispatch"] == "accepted"
                    assert verify(receipt)["startConfirmed"]
                    assert len(proofs) == 2 and len(captured) == before + 1
                    assert start(alice, a, request=key)["state"] == "accepted"
            # A late, verified callback settles the outcome without changing the transport history.
            assert callback(before, value={"value": 14})[0] == 200
            state = call(status_url, token=alice)
            assert state["dispatch"] == "unknown" and state["outcome"] == "COMPLETED"
            assert state["sequence"] == 1 and len(captured) == before + 1
            assert state["startConfirmed"]
            print(
                "PASS: uncertain acknowledgements, deduplication, late results and status after restart",
                flush=True,
            )
            call("/api/access/apps/" + apps[0]["id"] + "/grants/alice", "PUT", [])
            call(status_url, token=alice, status=403)
            cancel(receipt, status=403)
            verify(receipt, status=403)
            history(alice, a, first["executionId"], 403)
            assert callback(1)[0] == 403
            call("/auth/logout", "POST", token=bob)
            assert callback(2)[0] == 403
            print(
                "PASS: raw SSE exact-target delivery; user/tab/page/App isolation and replay; forged/duplicate/late callbacks; request idempotency; restart, revocation and logout",
                flush=True,
            )
    finally:
        sandbox.shutdown()
        sandbox.server_close()
        engine.shutdown()
        engine.server_close()
        thread.join(timeout=5)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--database",
        choices=("postgres", "mysql"),
        help="Run the restart subset in a disposable Docker database",
    )
    args = parser.parse_args()
    if args.database:
        from test_database_upgrade import database

        with database(args.database) as options:
            main(options)
    else:
        main()
