"""Viewer -> real Node-RED plugin -> scoped callback -> Viewer, in controlled mode."""

import functools
import http.client
import http.server
import json
import os
import secrets
import sqlite3
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

from playwright.sync_api import expect, sync_playwright
from service_fixture import ROOT, ServiceFixture, free_port
from test_scoped_workflow import preview_server


def main():
    script = os.environ.get("NODE_RED_SCRIPT")
    if not script or not Path(script).is_file():
        raise RuntimeError("Set NODE_RED_SCRIPT to an installed Node-RED red.js")
    port = free_port()
    ingress = secrets.token_urlsafe(24)
    connections = []
    ports = {port}
    for name in ("north", "south"):
        candidate = free_port()
        while candidate in ports:
            candidate = free_port()
        ports.add(candidate)
        connections.append(
            {
                "type": "nodered",
                "id": name,
                "engineUser": name,
                "token": secrets.token_urlsafe(24),
                "startUrl": f"http://127.0.0.1:{candidate}/panelion/execute",
                "handlers": {"calculate": str(uuid.uuid4())},
            }
        )
    preview_id = str(uuid.uuid4())
    previews = []
    sandbox = preview_server(preview_id, previews, port)
    env = {
        "KANBAN_PREVIEW_HANDLER": preview_id,
        "KANBAN_PREVIEW_TOKEN": "preview-only",
        "KANBAN_PREVIEW_URL": f"http://127.0.0.1:{sandbox.server_port}/preview",
        "SPRING_APPLICATION_JSON": json.dumps(
            {"kanban": {"workflow": {"connections": connections}}}
        ),
        "KANBAN_ACCESS_MODE": "controlled",
        "KANBAN_WORKFLOW_TYPE": "nodered",
        "KANBAN_WORKFLOW_START_URL": f"http://127.0.0.1:{port}/panelion/execute",
        "KANBAN_WORKFLOW_TOKEN": ingress,
        "KANBAN_WORKFLOW_BASE_URL": f"http://127.0.0.1:{port}/red",
    }
    with sandbox, ServiceFixture(env) as service:
        admin = service.login()["access_token"]

        def call(path, method="GET", body=None):
            status, value = service.call(path, method, body, admin)
            assert status == 200, (path, status)
            if "code" in value:
                assert value["code"] == 0, (path, value)
                return value.get("result")
            return value

        for username in ("alice", "designer", "nodered"):
            call("/auth/register", "POST", {"userName": username, "passWord": service.password})
        executor = service.login("nodered")["access_token"]
        runtime = service.directory / "node-red"
        runtime.mkdir()
        flows = [
            {
                "id": "double",
                "type": "tab",
                "label": "Double quantity",
                "info": json.dumps({"kanban": {"handlerId": preview_id}}),
            },
            {"id": "conn", "type": "panelion-connection", "baseUrl": service.base},
            {
                "id": "event",
                "z": "double",
                "type": "panelion-event",
                "connection": "conn",
                "wires": [["calculate"]],
            },
            {
                "id": "calculate",
                "z": "double",
                "type": "function",
                "name": "Double",
                "func": "msg.payload={value:Number(msg.payload.quantity)*2}; return msg;",
                "outputs": 1,
                "wires": [["reply"]],
            },
            {
                "id": "reply",
                "z": "double",
                "type": "panelion-reply",
                "output": "calculated",
                "wires": [],
            },
        ]
        for flow in flows:
            if flow.get("z") == "double":
                flow.update(x={"event": 180, "calculate": 420, "reply": 660}[flow["id"]], y=180)

        def start_runtime(runtime, port, ingress, executor, flows):
            (runtime / "flows.json").write_text(json.dumps(flows))
            (runtime / "flows_cred.json").write_text(
                json.dumps({"conn": {"token": executor, "ingress": ingress}})
            )
            settings = {
                "uiPort": port,
                "uiHost": "127.0.0.1",
                "httpAdminRoot": "/red",
                "httpNodeRoot": "/",
                "userDir": str(runtime),
                "flowFile": "flows.json",
                "nodesDir": str(ROOT / "integrations/node-red"),
                "credentialSecret": False,
                "editorTheme": {"tours": False},
                "logging": {"console": {"level": "info"}},
            }
            (runtime / "settings.js").write_text("module.exports=" + json.dumps(settings) + ";")
            process = service.start_process(
                [
                    os.environ.get("NODE_BIN", "node"),
                    script,
                    "--settings",
                    str(runtime / "settings.js"),
                ],
                runtime.name,
            )
            for _ in range(120):
                if process.poll() is not None:
                    raise RuntimeError("Node-RED exited")
                if "Started flows" in (service.directory / (runtime.name + ".log")).read_text(
                    errors="replace"
                ):
                    break
                time.sleep(0.25)
            else:
                raise TimeoutError("Node-RED startup timed out")
            return process

        start_runtime(runtime, port, ingress, executor, flows)
        boundary = "panelion-" + secrets.token_hex(8)
        body = (
            f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="probe.js"\r\nContent-Type: application/javascript\r\n\r\n'.encode()
            + (ROOT / "scripts/fixtures/reply-probe.js").read_bytes()
            + f"\r\n--{boundary}--\r\n".encode()
        )
        upload = urllib.request.Request(
            service.base + "/file?fileType=script",
            data=body,
            method="PUT",
            headers={
                "Authorization": "Bearer " + admin,
                "Content-Type": "multipart/form-data; boundary=" + boundary,
            },
        )
        with urllib.request.urlopen(upload, timeout=20) as response:
            src = json.load(response)["result"]["src"]
        group = call("/widgetGroups", "POST", {"name": "Workflow"})
        widget = call(
            "/widgets/create",
            "POST",
            {
                "name": "Probe",
                "widgetName": "Probe",
                "groupId": group["id"],
                "groupName": "Workflow",
                "src": src,
                "propertiesString": "{}",
                "eventsString": json.dumps(
                    {
                        "emits": [{"name": "calculate"}],
                        "listens": [{"name": "in"}, {"name": "calculated"}],
                    }
                ),
                "metaString": json.dumps(
                    {"format": "custom-element", "runtime": "vue2", "tag": "panelion-reply-probe"}
                ),
            },
        )
        app = call("/app", "POST", {"name": "Scoped workflow", "stats": {}})
        page = call(
            "/pages",
            "POST",
            {
                "appId": app["id"],
                "name": "Calculate",
                "title": "Calculate",
                "path": "Calculate",
                "disabled": False,
                "styles": {},
                "options": {},
                "navcomponent": {},
            },
        )
        panels = call("/panels?type=0&view=list&idType=page&id=" + page["id"])
        panel = next(p for p in panels if p["parentCode"] is not None and "_back" not in p["code"])
        placed = call(
            "/widgets",
            "POST",
            {
                "widgetId": widget["id"],
                "widgetName": "Probe_0",
                "panelId": panel["id"],
                "index": 0,
                "data": {},
            },
        )
        call(
            "/widgets",
            "PUT",
            {
                "widgetId": placed["id"],
                "panelId": panel["id"],
                "index": 0,
                "data": {"listenEvent": "calculated"},
            },
        )
        call("/api/v1/access/apps/" + app["id"] + "/handler-grants", "PUT", ["double"])
        handler_id = call("/api/v1/access/apps/" + app["id"] + "/handlers")[0]["id"]
        binding = call(
            "/app/event",
            "POST",
            {
                "handler": handler_id,
                "eventName": "calculate",
                "enabled": True,
                "target": {"appId": app["id"], "pageId": page["id"], "widgetId": placed["id"]},
                "data": {
                    "inputs": {"quantity": placed["id"]},
                    "outputs": {"calculated": placed["id"]},
                },
            },
        )
        call("/app?appId=" + app["id"], "PUT", {**app, "homeUrl": page["id"]})
        call("/app/publishApp", "POST", {"id": app["id"]})
        app.update(isRelease=True, homeUrl=page["id"])
        call("/app?appId=" + app["id"], "PUT", app)
        call("/api/access/apps/" + app["id"] + "/grants/alice", "PUT", ["read", "execute"])
        call("/api/access/apps/" + app["id"] + "/grants/designer", "PUT", ["read", "edit"])
        other = call("/app", "POST", {"name": "Second application", "stats": {}})
        call("/api/access/apps/" + other["id"] + "/grants/designer", "PUT", ["read", "edit"])
        designer = service.login("designer")["access_token"]

        def catalog(target):
            status, body = service.call(
                "/api/v1/access/apps/" + target["id"] + "/handlers", token=designer
            )
            assert status == 200 and body["code"] == 0
            return {handler["name"] for handler in body["result"]}

        other_grants = "/api/v1/access/apps/" + other["id"] + "/handler-grants"
        assert catalog(app) == {"double"} and not catalog(other)
        call(other_grants, "PUT", ["double"])
        assert catalog(other) == {"double"}
        dist = Path(os.environ.get("KANBAN_VIEWER_DIST", ROOT / "maps-flexible-kanban-viewer/dist"))

        class Handler(http.server.SimpleHTTPRequestHandler):
            def log_message(self, *_args):
                pass

            def proxy(self):
                connection = http.client.HTTPConnection("127.0.0.1", service.port, timeout=20)
                try:
                    data = self.rfile.read(int(self.headers.get("Content-Length", 0)))
                    headers = {
                        k: v
                        for k, v in self.headers.items()
                        if k.lower() not in {"host", "connection"}
                    }
                    connection.request(self.command, self.path, body=data or None, headers=headers)
                    response = connection.getresponse()
                    self.send_response(response.status)
                    for key, value in response.getheaders():
                        if key.lower() not in {"transfer-encoding", "connection"}:
                            self.send_header(key, value)
                    self.end_headers()
                    while True:
                        chunk = response.read1(65536)
                        if not chunk:
                            break
                        self.wfile.write(chunk)
                        self.wfile.flush()
                except (
                    BrokenPipeError,
                    TimeoutError,
                    ConnectionResetError,
                    http.client.IncompleteRead,
                ):
                    pass
                finally:
                    connection.close()

            def do_GET(self):
                if self.path.startswith("/flexible-kanban/"):
                    self.proxy()
                else:
                    super().do_GET()

            do_POST = proxy
            do_PUT = proxy
            do_DELETE = proxy

        server = http.server.ThreadingHTTPServer(
            ("127.0.0.1", 0), functools.partial(Handler, directory=str(dist))
        )
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            with sync_playwright() as playwright:
                browser = playwright.chromium.launch()
                try:
                    errors = []
                    views = []
                    editor = browser.new_context(
                        locale="zh-CN", viewport={"width": 1440, "height": 1100}
                    ).new_page()
                    editor.on(
                        "pageerror",
                        lambda error: (errors.append(error.stack), print(error.stack, flush=True)),
                    )

                    def open_node(node):
                        editor.locator(".red-ui-shade:visible").wait_for(state="hidden")
                        # Node-RED compares the two mousedown times with Date.now() and
                        # ignores a double click if both land in the same millisecond.
                        editor.locator(f"#{node} rect.red-ui-flow-node").dblclick(delay=50)
                        expect(editor.locator("#dialog-form")).to_be_visible()

                    editor.goto(f"http://127.0.0.1:{port}/red/")
                    editor.get_by_role("button", name="No, do not enable notifications").click(
                        timeout=20000
                    )
                    open_node("event")
                    editor.locator("#panelion-editor-user").fill("alice")
                    editor.locator("#panelion-editor-password").fill("wrong-password")
                    editor.get_by_role("button", name="登录并加载应用").click()
                    expect(editor.locator("#panelion-editor-status")).to_contain_text(
                        "登录失败", timeout=15000
                    )
                    editor.locator("#panelion-editor-password").fill(service.password)
                    editor.get_by_role("button", name="登录并加载应用").click()
                    expect(editor.locator("#panelion-editor-status")).to_contain_text(
                        "没有可用", timeout=15000
                    )
                    editor.locator("#panelion-editor-user").fill("designer")
                    editor.locator("#panelion-editor-password").fill(service.password)
                    editor.get_by_role("button", name="登录并加载应用").click()
                    expect(editor.locator("#panelion-editor-app")).to_contain_text(
                        "Scoped workflow", timeout=15000
                    )
                    editor.locator("#panelion-editor-app").select_option(app["id"])
                    expect(editor.locator("#panelion-editor-page")).to_contain_text("Calculate")
                    editor.locator("#panelion-editor-page").select_option(page["id"])
                    expect(editor.locator("#panelion-editor-binding")).to_contain_text("calculate")
                    editor.locator("#panelion-editor-binding").select_option(binding["id"])
                    expect(editor.locator("#panelion-editor-target")).to_contain_text(
                        "calculated → Calculate / Probe_0"
                    )
                    expect(editor.locator("#panelion-editor-password")).to_have_value("")
                    editor.get_by_role("button", name="完成", exact=True).click()
                    expect(editor.locator("#dialog-form")).not_to_be_visible()
                    with editor.expect_response(
                        lambda response: response.url.endswith("/red/flows")
                        and response.request.method == "POST"
                    ) as deployed:
                        editor.locator("#red-ui-header-button-deploy").click()
                    assert deployed.value.ok
                    expect(editor.get_by_text("部署成功", exact=True)).to_be_visible()
                    open_node("event")
                    expect(editor.locator("#panelion-editor-app")).to_contain_text(
                        "Scoped workflow", timeout=15000
                    )
                    expect(editor.locator("#panelion-editor-password")).to_have_value("")
                    editor.get_by_role("button", name="取消", exact=True).click()
                    expect(editor.locator("#dialog-form")).not_to_be_visible()

                    open_node("reply")
                    expect(editor.locator("#panelion-reply-target")).to_contain_text(
                        "App：Scoped workflow"
                    )
                    expect(editor.locator("#panelion-reply-target")).to_contain_text(
                        "Page：Calculate"
                    )
                    expect(editor.locator("#panelion-reply-target")).to_contain_text(
                        "元件：Probe_0"
                    )
                    editor.locator("#node-input-output").fill("undeclared")
                    expect(editor.locator("#panelion-reply-target")).to_contain_text(
                        "未在所选绑定中声明"
                    )
                    editor.get_by_role("button", name="取消", exact=True).click()
                    expect(editor.locator("#dialog-form")).not_to_be_visible()
                    with urllib.request.urlopen(f"http://127.0.0.1:{port}/red/flows") as response:
                        exported = response.read().decode()
                    for secret in (service.password, executor, ingress):
                        assert secret not in exported
                    exported_nodes = json.loads(exported)
                    assert (
                        next(row for row in exported_nodes if row["id"] == "event")["sourceBinding"]
                        == binding["id"]
                    )
                    print(
                        "PASS: real editor personal login, read-only empty state, App/Page/event selection, output target, scoped deploy and credential-free flow export",
                        flush=True,
                    )
                    for _ in range(2):
                        context = browser.new_context(viewport={"width": 1440, "height": 1000})
                        view = context.new_page()
                        view.on("pageerror", lambda error: errors.append(str(error)))
                        view.goto(f"http://127.0.0.1:{server.server_port}/#/login")
                        view.get_by_placeholder("用户名", exact=True).fill("alice")
                        view.get_by_placeholder("密码", exact=True).fill(service.password)
                        view.get_by_role("button", name="登录", exact=True).click()
                        view.get_by_text("Scoped workflow", exact=True).click(timeout=30000)
                        try:
                            expect(view.locator("panelion-reply-probe")).to_be_visible(
                                timeout=15000
                            )
                        except AssertionError:
                            print(
                                "PAGE",
                                view.url,
                                view.locator("body").inner_text()[:3000],
                                "ERRORS",
                                errors,
                                flush=True,
                            )
                            raise
                        views.append(view)
                    views[0].get_by_role("button", name="Calculate", exact=True).click()
                    try:
                        expect(views[0].get_by_label("Result", exact=True)).to_have_text(
                            "14", timeout=15000
                        )
                    except AssertionError:
                        print(
                            "NODE-RED",
                            (service.directory / "node-red.log").read_text()[-4000:],
                            flush=True,
                        )
                        print("BODY", views[0].locator("body").inner_text()[-1500:], flush=True)
                        raise
                    expect(views[1].get_by_label("Result", exact=True)).to_have_text("Waiting")
                    views[1].get_by_label("Quantity", exact=True).fill("3")
                    views[1].get_by_role("button", name="Calculate", exact=True).click()
                    expect(views[1].get_by_label("Result", exact=True)).to_have_text(
                        "6", timeout=15000
                    )
                    expect(views[0].get_by_label("Result", exact=True)).to_have_text("14")
                    # Lose the committed POST response and the initial SSE connection.
                    # Recovery must use the original request key without running the flow again.
                    view = views[0]
                    requests = []
                    view.on(
                        "request",
                        lambda request: requests.append(request.method)
                        if "/workflow/requests" in request.url
                        else None,
                    )

                    def lose_ack(route):
                        assert route.fetch().status == 202
                        route.abort("connectionfailed")

                    view.route("**/workflow/requests", lose_ack, times=1)
                    view.route("**/executions/*/stream?*", lambda route: route.abort(), times=1)
                    view.get_by_label("Quantity", exact=True).fill("9")
                    view.get_by_role("button", name="Calculate", exact=True).click()
                    expect(views[0].get_by_label("Result", exact=True)).to_have_text(
                        "18", timeout=15000
                    )
                    assert requests == ["POST", "GET"], requests
                    requests.clear()
                    # Hold the first stream away from the tab, then reload after acceptance.
                    view.route(
                        "**/executions/*/stream?*", lambda route: route.fulfill(status=503), times=1
                    )
                    view.get_by_label("Quantity", exact=True).fill("12")
                    with view.expect_response(lambda r: "/stream?" in r.url and r.status == 503):
                        view.get_by_role("button", name="Calculate", exact=True).click()
                    saved = view.evaluate(
                        "JSON.parse(sessionStorage.getItem('panelion.workflow.pending'))"
                    )
                    assert len(saved) == 1 and set(saved[0]) == {
                        "appId",
                        "pageId",
                        "subscriptionId",
                        "clientRequestId",
                        "deadline",
                        "after",
                    }
                    # The tab retained a cursor newer than the restored server log.
                    saved[0]["after"] = 999
                    view.evaluate(
                        "v => sessionStorage.setItem('panelion.workflow.pending', JSON.stringify(v))",
                        saved,
                    )
                    with view.expect_response(lambda r: "/stream?" in r.url and r.status == 409):
                        view.reload()
                    expect(view.get_by_label("Result", exact=True)).to_have_text(
                        "24", timeout=15000
                    )
                    assert requests == ["POST", "GET", "GET"], requests
                    view.wait_for_function("!sessionStorage.getItem('panelion.workflow.pending')")
                    expect(views[1].get_by_label("Result", exact=True)).to_have_text("6")
                    print(
                        "PASS: lost acknowledgement, disconnected SSE and stale cursor resume without another POST"
                    )
                    assert not errors, errors
                    print(
                        "PASS: controlled Viewer -> real Node-RED Event/Reply plugin -> scoped callback/SSE; two browser contexts do not cross-update",
                        flush=True,
                    )

                    def admin_flows(change=None):
                        request = urllib.request.Request(
                            f"http://127.0.0.1:{port}/red/flows",
                            data=None if change is None else json.dumps(change).encode(),
                            headers={
                                "Content-Type": "application/json",
                                "Node-RED-API-Version": "v2",
                            },
                        )
                        with urllib.request.urlopen(request, timeout=30) as response:
                            assert response.status == 200
                            return json.load(response)

                    def deploy(nodes):
                        return admin_flows({"rev": admin_flows()["rev"], "flows": nodes})["rev"]

                    def manifest(target="double", port=port, ingress=ingress):
                        request = urllib.request.Request(
                            f"http://127.0.0.1:{port}/panelion/execute/manifest?handler={target}",
                            headers={"Authorization": "Bearer " + ingress},
                        )
                        for _ in range(100):
                            try:
                                with urllib.request.urlopen(request, timeout=5) as response:
                                    return json.load(response)["revision"]
                            except urllib.error.HTTPError as error:
                                if error.code != 404:
                                    raise
                                time.sleep(0.1)
                        raise AssertionError("Node-RED entry did not restart")

                    event = next(row for row in exported_nodes if row["id"] == "event")
                    assert event["sourceRestricted"] and event["sourceApp"] == app["id"]
                    # Pinning a deployment must not silently change Panelion permissions.
                    assert catalog(app) == catalog(other) == {"double"}
                    call(other_grants, "PUT", ["navigate", "refresh"])
                    assert "double" in catalog(app)
                    assert "double" not in catalog(other)
                    assert {"navigate", "refresh"} <= catalog(other)
                    print(
                        "PASS: Panelion grants independent of Node-RED source pinning across two apps",
                        flush=True,
                    )
                    event["sourceRestricted"] = False
                    deploy(exported_nodes)
                    alice = service.login("alice")["access_token"]
                    contract = {
                        "inputs": {"quantity": placed["id"]},
                        "outputs": {"calculated": placed["id"]},
                        "inputSchema": {
                            "type": "object",
                            "properties": {"quantity": {"type": "integer", "minimum": 1}},
                            "required": ["quantity"],
                            "additionalProperties": False,
                        },
                        "outputSchemas": {
                            "calculated": {
                                "type": "object",
                                "properties": {"value": {"type": "integer"}},
                                "required": ["value"],
                                "additionalProperties": False,
                            }
                        },
                    }

                    def bind(handler, widget_id, binding_id, revision):
                        return call(
                            "/app/event",
                            "POST",
                            {
                                **({"id": binding_id} if binding_id else {}),
                                "handler": handler,
                                "eventName": "calculate",
                                "enabled": True,
                                "target": {
                                    "appId": app["id"],
                                    "pageId": page["id"],
                                    "widgetId": widget_id,
                                },
                                "data": {
                                    **contract,
                                    "inputs": {"quantity": widget_id},
                                    "outputs": {"calculated": widget_id},
                                    "workflowRevision": revision,
                                },
                            },
                        )

                    def pin(target="double"):
                        contract["workflowRevision"] = manifest(target)
                        bind(handler_id, placed["id"], binding["id"], contract["workflowRevision"])
                        return publish()

                    workflow = "/api/v2/workflow"

                    def publish(restore=None):
                        draft = call(workflow + "/drafts?app-id=" + app["id"])
                        request = {"appId": app["id"], "expectedRevision": draft["revision"]}
                        if restore is not None:
                            request["previousPublishedRevision"] = restore
                        validation = call(workflow + "/validations", "POST", request)
                        request.update(
                            validationDigest=validation["validationDigest"],
                            idempotencyKey=str(uuid.uuid4()),
                        )
                        call(
                            workflow + ("/rollbacks" if restore is not None else "/releases"),
                            "POST",
                            request,
                        )
                        status, sub = service.call(
                            "/api/v2/workflow/subscriptions",
                            "POST",
                            {"appId": app["id"], "pageId": page["id"]},
                            alice,
                        )
                        assert status == 200, (status, sub)
                        return sub

                    def execute(sub, key, quantity=7, binding_id=binding["id"]):
                        return service.call(
                            "/api/v2/workflow/requests",
                            "POST",
                            {
                                "subscriptionId": sub["id"],
                                "bindingId": binding_id,
                                "clientRequestId": key,
                                "data": {"quantity": quantity},
                            },
                            alice,
                        )

                    def result(sub, receipt, expected):
                        for _ in range(60):
                            status, rows = service.call(
                                "/api/v2/workflow/executions/"
                                + receipt["executionId"]
                                + "/results?subscriptionId="
                                + sub["id"],
                                token=alice,
                            )
                            assert status == 200, (status, rows)
                            if rows:
                                assert json.loads(rows[0]["result"]["json"])["value"] == expected, (
                                    rows
                                )
                                return
                            time.sleep(0.1)
                        raise AssertionError("Scoped result did not arrive")

                    contract["workflowRevision"] = manifest()
                    bind(handler_id, placed["id"], binding["id"], contract["workflowRevision"])
                    draft = call(workflow + "/drafts?app-id=" + app["id"])
                    trial = call(
                        workflow + "/previews",
                        "POST",
                        {
                            "appId": app["id"],
                            "expectedRevision": draft["revision"],
                            "pageId": page["id"],
                            "bindingId": binding["id"],
                            "data": {"quantity": 7},
                        },
                    )
                    assert trial["outputs"] == {"calculated": {"value": 14}} and len(previews) == 1
                    sandbox.shutdown()
                    sub = publish()
                    assert execute(sub, "invalid", "7")[0] == 422
                    status, receipt = execute(sub, "pinned")
                    assert status == 202, (status, receipt)
                    result(sub, receipt, 14)
                    first_version = call(workflow + "/releases?app-id=" + app["id"])[0][
                        "releaseVersion"
                    ]
                    double_nodes = json.loads(json.dumps(exported_nodes))
                    previous = contract["workflowRevision"]
                    next(row for row in exported_nodes if row["id"] == "calculate")["func"] = (
                        "msg.payload={value:Number(msg.payload.quantity)*3}; return msg;"
                    )
                    # Two editors read the same revision. The second cannot put the old code back.
                    stale = admin_flows()
                    current = deploy(exported_nodes)
                    assert current != stale["rev"]
                    try:
                        admin_flows(stale)
                    except urllib.error.HTTPError as error:
                        assert error.code == 409
                    else:
                        raise AssertionError("A stale flow deployment overwrote a newer revision")
                    assert admin_flows()["rev"] == current
                    assert manifest() != previous
                    assert execute(sub, "drift")[0] == 409
                    sub = pin()
                    status, receipt = execute(sub, "republished")
                    assert status == 202, (status, receipt)
                    result(sub, receipt, 21)
                    deploy(double_nodes)
                    assert manifest() == previous
                    sub = publish(first_version)
                    status, receipt = execute(sub, "restored")
                    assert status == 202
                    result(sub, receipt, 14)
                    restored = views[1]
                    restored.reload()
                    expect(restored.get_by_label("Result", exact=True)).to_have_text(
                        "Waiting", timeout=15000
                    )
                    restored.get_by_role("button", name="Calculate", exact=True).click()
                    expect(restored.get_by_label("Result", exact=True)).to_have_text(
                        "14", timeout=15000
                    )
                    print(
                        "PASS: Node-RED validated release and rollback 14 -> 21 -> 14", flush=True
                    )
                    print(
                        "PASS: stale deployment rejected, invalid input, drift rejection and re-pin/publish recovery",
                        flush=True,
                    )

                    grants_url = "/api/access/apps/" + app["id"] + "/grants/alice"
                    limits = f"/api/v2/access/apps/{app['id']}/pages/"
                    source_limit = limits + page["id"] + "/limits/alice"
                    contract["delivery"] = "page"
                    sub = pin()
                    assert execute(sub, "no-page-grant")[0] == 403
                    call(grants_url, "PUT", ["read", "execute", "pageSend"])
                    call(source_limit, "PUT", ["read"])
                    assert execute(sub, "read-only")[0] == 403
                    call(source_limit, "DELETE")
                    for view in views:
                        with view.expect_response(
                            lambda r: "/deliveries?" in r.url and r.status == 200
                        ):
                            view.reload()
                        expect(view.get_by_label("Result", exact=True)).to_have_text("Waiting")
                    views[0].get_by_label("Quantity", exact=True).fill("11")
                    views[0].get_by_role("button", name="Calculate", exact=True).click()
                    for view in views:
                        expect(view.get_by_label("Result", exact=True)).to_have_text(
                            "22", timeout=15000
                        )
                    print(
                        "PASS: explicit page grant, read-only override and live delivery to two Viewers",
                        flush=True,
                    )

                    target_page = call(
                        "/pages",
                        "POST",
                        {
                            "appId": app["id"],
                            "name": "Monitor",
                            "disabled": False,
                            "styles": {},
                            "options": {},
                            "navcomponent": {},
                        },
                    )["id"]
                    slots = call("/panels?type=0&view=list&idType=page&id=" + target_page)
                    slot = next(
                        p for p in slots if p["parentCode"] is not None and "_back" not in p["code"]
                    )
                    output = call(
                        "/widgets",
                        "POST",
                        {
                            "widgetId": widget["id"],
                            "panelId": slot["id"],
                            "widgetName": "Probe_1",
                            "index": 0,
                            "data": {},
                        },
                    )["id"]
                    contract.update(
                        delivery="broadcast", broadcastTargets={target_page: {"calculated": output}}
                    )
                    contract["broadcastTargets"][target_page]["calculated"] = placed["id"]
                    bind(handler_id, placed["id"], binding["id"], contract["workflowRevision"])
                    draft = call(workflow + "/drafts?app-id=" + app["id"])
                    assert (
                        service.call(
                            workflow + "/validations",
                            "POST",
                            {"appId": app["id"], "expectedRevision": draft["revision"]},
                            admin,
                        )[0]
                        == 422
                    )
                    contract["broadcastTargets"][target_page]["calculated"] = output
                    sub = pin()
                    assert execute(sub, "no-broadcast")[0] == 403
                    call(grants_url, "PUT", ["read", "execute", "broadcast"])

                    def listen(target, token=designer):
                        status, reader = service.call(
                            workflow + "/subscriptions",
                            "POST",
                            {"appId": app["id"], "pageId": target, "receiveShared": True},
                            token,
                        )
                        assert status == 200
                        return reader

                    def inbox(reader, after=0, token=designer):
                        return service.call(
                            workflow
                            + "/subscriptions/"
                            + reader["id"]
                            + "/deliveries?after="
                            + str(after),
                            token=token,
                        )

                    monitor = listen(target_page)
                    unrelated = listen(page["id"])
                    assert monitor["receiveShared"] and not unrelated["receiveShared"]
                    status, receipt = execute(sub, "broadcast")
                    assert status == 202, (status, receipt)
                    result(sub, receipt, 14)
                    assert execute(sub, "broadcast")[1]["executionId"] == receipt["executionId"]
                    assert inbox(monitor, token=alice)[0] == 403
                    assert not inbox(unrelated)[1]["items"]
                    assert not inbox(listen(target_page))[1]["items"]
                    status, batch = inbox(monitor)
                    assert status == 200 and len(batch["items"]) == 1, batch
                    item = batch["items"][0]
                    assert set(item) == {"offset", "target", "result"}
                    assert item["target"]["widgetId"] == output
                    assert json.loads(item["result"]["json"])["value"] == 14
                    assert not inbox(monitor, batch["after"])[1]["items"]
                    for view in views:
                        view.context.close()
                    service.restart()
                    assert inbox(monitor)[1] == batch
                    call(grants_url, "PUT", ["read", "execute"])
                    assert not inbox(monitor)[1]["items"]
                    call(grants_url, "PUT", ["read", "execute", "broadcast"])
                    dest_limit = limits + target_page + "/limits/designer"
                    call(dest_limit, "PUT", [])
                    assert inbox(monitor)[0] == 403
                    assert all(
                        p["id"] != target_page
                        for p in service.call(
                            "/pages?appId=" + app["id"] + "&type=1", token=designer
                        )[1]["result"]
                    )
                    assert (
                        service.call(
                            workflow + "/targets?appId=" + app["id"] + "&pageId=" + target_page,
                            token=designer,
                        )[0]
                        == 404
                    )
                    assert (
                        service.call(
                            workflow + "/drafts?app-id=" + app["id"] + "&page-id=" + target_page,
                            token=designer,
                        )[0]
                        == 404
                    )
                    call(dest_limit, "DELETE")
                    assert inbox(monitor)[0] == 403
                    del contract["broadcastTargets"], contract["delivery"]
                    call(grants_url, "PUT", ["read", "execute"])
                    print(
                        "PASS: published broadcast targets, recipient snapshot, cursor replay and revocation",
                        flush=True,
                    )

                    # Two UUID entries share the tab and the reply node, but not grants or code.
                    triple = "11111111-1111-4111-8111-111111111111"
                    plus_one = "22222222-2222-4222-8222-222222222222"
                    event["handlerId"] = triple
                    exported_nodes.extend(
                        [
                            dict(event, id="second", handlerId=plus_one, wires=[["increment"]]),
                            {
                                "id": "increment",
                                "z": "double",
                                "type": "function",
                                "func": "msg.payload={value:msg.payload.quantity+1};return msg;",
                                "outputs": 1,
                                "wires": [["reply"]],
                            },
                        ]
                    )
                    deploy(exported_nodes)
                    manifest(triple)
                    assert not catalog(app)  # The old tab grant cannot authorize either entry.
                    call(
                        "/api/v1/access/apps/" + app["id"] + "/handler-grants",
                        "PUT",
                        [triple, plus_one],
                    )
                    call(other_grants, "PUT", [plus_one])
                    assert catalog(app) == {triple, plus_one} and catalog(other) == {plus_one}
                    for handler_id, expected in [(triple, 21), (plus_one, 8)]:
                        sub = pin(handler_id)
                        status, receipt = execute(sub, handler_id)
                        assert status == 202, (status, receipt)
                        result(sub, receipt, expected)
                    print(
                        "PASS: same-tab Event UUIDs, independent grants and shared Reply",
                        flush=True,
                    )
                    # Separate deployments with the same local name and independent credentials.
                    engine_ids = [c["handlers"]["calculate"] for c in connections]
                    grants = "/api/v1/access/apps/" + app["id"] + "/handler-grants"
                    call(grants, "PUT", ["calculate"])
                    assert not catalog(app)
                    call(grants, "PUT", engine_ids)
                    choices = call("/api/v1/access/apps/" + app["id"] + "/handlers")
                    assert {h["qualifiedName"] for h in choices} == {
                        "north.calculate",
                        "south.calculate",
                    }
                    assert all(c["token"] not in json.dumps(choices) for c in connections)
                    assert all(
                        h["workflowCapabilities"] == ["REVISION_GUARD", "START", "STATUS"]
                        for h in choices
                    )
                    second = call(
                        "/widgets",
                        "POST",
                        {
                            "widgetId": widget["id"],
                            "widgetName": "Probe_1",
                            "panelId": panel["id"],
                            "index": 1,
                            "data": {"listenEvent": "calculated"},
                        },
                    )
                    instances = {}
                    bindings = {}
                    for connection, expression, source in zip(
                        connections, ["*3", "+1"], [placed, second], strict=True
                    ):
                        name = connection["id"]
                        handler_id = connection["handlers"]["calculate"]
                        call(
                            "/auth/register",
                            "POST",
                            {"userName": name, "passWord": service.password},
                        )
                        key = service.login(name)["access_token"]
                        assert service.call("/api/v2/workflow/targets", token=key)[0] == 403
                        directory = service.directory / name
                        directory.mkdir()
                        nodes = json.loads(json.dumps(flows))
                        next(n for n in nodes if n["id"] == "event")["handlerId"] = handler_id
                        next(n for n in nodes if n["id"] == "calculate")["func"] = (
                            "if (msg.payload.quantity===13) return null;"
                            "msg.payload={value:msg.payload.quantity"
                            + expression
                            + "}; return msg;"
                        )
                        listen_port = urllib.parse.urlsplit(connection["startUrl"]).port
                        instances[name] = start_runtime(
                            directory, listen_port, connection["token"], key, nodes
                        )
                        revision = manifest(handler_id, listen_port, connection["token"])
                        bindings[name] = bind(
                            handler_id,
                            source["id"],
                            binding["id"] if source == placed else None,
                            revision,
                        )["id"]

                    sub = publish()
                    assert bindings["north"] != bindings["south"]
                    replies = {}
                    for name, expected in [("north", 21), ("south", 8)]:
                        status, receipt = execute(sub, name, binding_id=bindings[name])
                        assert status == 202 and receipt["state"] == "accepted", (status, receipt)
                        result(sub, receipt, expected)
                        url = (
                            "/api/v2/workflow/executions/"
                            + receipt["executionId"]
                            + "?subscription-id="
                        )
                        status, state = service.call(url + sub["id"], token=alice)
                        assert (
                            status == 200
                            and state["outcome"] == "COMPLETED"
                            and state["sequence"] == 1
                        )
                        assert service.call(url + "wrong", token=alice)[0] == 403
                        assert service.call(url + sub["id"], token=designer)[0] == 403
                        replies[name] = receipt
                    # Simulate lost acknowledgement in this fixture only. The running engine
                    # has received the event but the flow deliberately sends no result.
                    status, task = execute(sub, "no-reply", 13, bindings["north"])
                    assert status == 202 and task["state"] == "accepted"
                    with sqlite3.connect(service.directory / "test.db") as db:
                        db.execute(
                            "UPDATE workflow_dispatch SET state='unknown' WHERE execution_id=?",
                            (task["executionId"],),
                        )
                    execution = "/api/v2/workflow/executions/" + task["executionId"]
                    check_url = execution + "/verifications?subscription-id=" + sub["id"]
                    status, verified = service.call(check_url, "POST", {}, alice)
                    assert status == 200 and verified["dispatch"] == "accepted", verified
                    assert verified["startConfirmed"] and verified["outcome"] == "PENDING"
                    status, stopped = service.call(
                        execution + "/cancellations",
                        "POST",
                        {"subscriptionId": sub["id"], "deliveryOnly": True},
                        alice,
                    )
                    assert status == 200 and stopped["cancellation"] == "DELIVERY_STOPPED"
                    print(
                        "PASS: live Node-RED admission check and delivery-only cancellation",
                        flush=True,
                    )
                    instances["north"].terminate()
                    instances["north"].wait(timeout=15)
                    assert execute(sub, "offline")[0] == 503
                    assert execute(sub, "north")[1] == replies["north"]
                    call(grants, "PUT", [engine_ids[1]])
                    assert execute(sub, "revoked")[0] == 403
                    assert execute(sub, "north")[0] == 403
                    status, receipt = execute(sub, "unaffected", binding_id=bindings["south"])
                    assert status == 202, (status, receipt)
                    result(sub, receipt, 8)
                    print(
                        "PASS: two independent runtimes, scoped status, isolated grants and outage",
                        flush=True,
                    )
                finally:
                    browser.close()
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=5)


if __name__ == "__main__":
    main()
