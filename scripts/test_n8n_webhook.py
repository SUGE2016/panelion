"""Exercise an authenticated n8n production webhook through Panelion Service."""

import json
import os
import threading
import time
import urllib.error
import urllib.request
from contextlib import ExitStack
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from service_fixture import ServiceFixture
from test_scoped_workflow import agent_calls


def exercise(base, hook, secret, revision):
    suffix = "/" + revision.split(":")[1]
    assert urllib.parse.urlsplit(base).hostname == "127.0.0.1"
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        client.open(base + hook + suffix, b"{}", timeout=6)
        raise AssertionError("Unauthenticated webhook")
    except urllib.error.HTTPError as err:
        assert err.code in (401, 403), err.code
    print("PASS webhook rejects anonymous request")
    conn = dict(
        id="automation",
        type="n8n",
        startUrl=base,
        handlers={"double": hook},
        token=secret,
    )
    posts = []
    late = threading.Event()

    class Relay(BaseHTTPRequestHandler):
        """Delay a real response past the adapter deadline. No retry or synthetic result."""

        def log_message(self, *args):
            pass

        def do_POST(self):
            manifest = self.path == "/webhook/" + hook + "/manifest"
            assert manifest or self.path == "/webhook/" + hook + suffix
            body = self.rfile.read(int(self.headers["Content-Length"]))
            data = json.loads(body)
            if manifest:
                assert data == {}
            else:
                assert set(data) == {"requestId", "executionId", "input"}
                posts.append(data["executionId"])
            request = urllib.request.Request(
                base + hook + ("/manifest" if manifest else suffix),
                body,
                headers={
                    "Content-Type": "application/json",
                    "Authorization": self.headers["Authorization"],
                },
            )
            with client.open(request, timeout=8) as upstream:
                result = upstream.read()
            delayed = not manifest and data["input"]["quantity"] == 9
            if delayed:
                time.sleep(11)
            try:
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(result)
            except (BrokenPipeError, ConnectionResetError):
                if not delayed:
                    raise
            finally:
                if delayed:
                    late.set()

    relay = ThreadingHTTPServer(("127.0.0.1", 0), Relay)
    conn["startUrl"] = f"http://127.0.0.1:{relay.server_port}/webhook/"
    env = {
        "SERVER_ADDRESS": "127.0.0.1",
        "KANBAN_ACCESS_MODE": "controlled",
        "SPRING_APPLICATION_JSON": json.dumps({"kanban": {"workflow": {"connections": [conn]}}}),
    }
    with relay, ExitStack() as stack:
        threading.Thread(target=relay.serve_forever, daemon=True).start()
        stack.callback(relay.shutdown)
        svc = stack.enter_context(ServiceFixture(env))
        admin = svc.login()["access_token"]

        def call(path, body=None, method=None, token=admin, status=200):
            code, data = svc.call(path, method or ("GET" if body is None else "POST"), body, token)
            assert code == status, (path.split("?")[0], code, status)
            if isinstance(data, dict) and "code" in data:
                assert data["code"] == 0, (path, data["code"])
                return data.get("result")
            return data

        call("/auth/register", {"userName": "operator", "passWord": svc.password})
        user = svc.login("operator")["access_token"]
        group = call("/widgetGroups", dict(name="routing"))
        catalog = call(
            "/widgets/create",
            dict(
                name="Probe",
                groupId=group["id"],
                componentName="Probe",
                src="/probe.js",
                propertiesString="{}",
                metaString="{}",
                eventsString=json.dumps(
                    {"emits": ["calculate"], "listens": [{"name": "calculated"}]}
                ),
            ),
        )

        def agent(operation, args):
            return agent_calls(svc, admin, operation, args)

        created = agent("create", dict(request="new-app", data={"name": "Webhook"}))
        app = created["resourceId"]

        def change(previous, operation, key=None, **data):
            return agent(
                operation,
                dict(
                    app=app,
                    request=key or operation + "-1",
                    revision=previous["revision"],
                    data=data,
                ),
            )

        page = change(created, "page", name="Page")
        placement = dict(panelId=page["panelId"], widgetId=catalog["id"], index=0)
        widget = change(page, "place", **placement)
        target = dict(appId=app, pageId=page["resourceId"], widgetId=widget["resourceId"])
        access = "/api/v1/access/apps/" + app
        call(access + "/handler-grants", [hook], "PUT")
        descriptor = call(access + "/handlers")[0]
        assert agent("handlers", {"app": app}) == [descriptor]
        assert descriptor["id"] == hook and descriptor["qualifiedName"] == "automation.double"
        assert descriptor["workflowCapabilities"] == ["REVISION_GUARD", "START"]
        assert conn["token"] not in json.dumps(descriptor)

        def schema(field, maximum):
            return {
                "type": "object",
                "properties": {field: {"type": "integer", "minimum": 1, "maximum": maximum}},
                "required": [field],
                "additionalProperties": False,
            }

        data = {
            "outputs": {"calculated": widget["resourceId"]},
            "workflowRevision": revision,
            "inputSchema": schema("quantity", 100),
            "outputSchemas": {"calculated": schema("value", 100)},
        }
        route = dict(
            handler=hook,
            eventName="calculate",
            pageId=page["resourceId"],
            widgetId=widget["resourceId"],
        )
        stale = change(
            widget,
            "bind",
            key="old-pin",
            **route,
            data={**data, "workflowRevision": "sha256:" + "0" * 64},
        )
        agent_calls(svc, admin, "validate", dict(app=app, revision=stale["revision"]), "409")
        assert not posts
        print("PASS stale pin rejected before dispatch, current pin required")
        bound = change(stale, "bind", **route, id=stale["resourceId"], data=data)
        args = dict(app=app, revision=bound["revision"])
        validated = agent("validate", args)
        agent("publish", dict(args, digest=validated["validationDigest"], request="release"))
        print("PASS CLI/MCP create, place, discover capabilities, bind, validate and publish")
        # Activating a new release is an independent operator decision.
        call(
            "/app?appId=" + app,
            dict(id=app, name="Webhook", isRelease=True, homeUrl=page["resourceId"], stats={}),
            "PUT",
        )
        call("/api/access/apps/" + app + "/grants/operator", ["read", "execute"], "PUT")
        api = "/api/v2/workflow"

        def subscribe():
            return call(
                api + "/subscriptions", dict(appId=app, pageId=page["resourceId"]), token=user
            )["id"]

        sub, other = subscribe(), subscribe()
        payload = dict(
            subscriptionId=sub,
            bindingId=bound["resourceId"],
            clientRequestId="first",
            data={"quantity": 7},
        )

        def start(key, quantity, status=202):
            return call(
                api + "/requests",
                dict(payload, clientRequestId=key, data={"quantity": quantity}),
                token=user,
                status=status,
            )

        def run_args(key, quantity):
            return dict(
                subscription=sub,
                binding=bound["resourceId"],
                request=key,
                data={"quantity": quantity},
            )

        start("bad-input", 0, 422)
        agent_calls(svc, user, "start", run_args("bad-input", 0), "422")
        assert len(posts) == 0
        first = agent_calls(svc, user, "start", run_args("first", 7))
        execution = first["executionId"]
        assert start("first", 7) == first and len(posts) == 1
        args = dict(subscription=sub, execution=execution)
        state = agent_calls(svc, user, "status", args)
        assert state == agent_calls(svc, user, "lookup", dict(subscription=sub, request="first"))
        assert state["dispatch"] == "accepted" and state["outcome"] == "COMPLETED"
        frames = agent_calls(svc, user, "results", args)
        assert len(frames) == 1
        assert frames == call(
            api + "/executions/" + execution + "/results?subscriptionId=" + sub, token=user
        )
        agent_calls(svc, user, "results", dict(args, subscription=other), "403")
        res = frames[0]
        assert res["executionId"] == execution and res["subscriptionId"] == sub
        assert all(res["target"][k] == v for k, v in target.items())
        assert json.loads(res["result"]["json"]) == {"value": 14}
        print(
            "PASS n8n 7 -> 14, API/CLI/MCP agree on result and one dispatch, second subscription isolated"
        )
        start("bad-output", 60, 422)
        assert len(posts) == 2
        print("PASS invalid input rejected before dispatch, invalid output rejected by router")
        slow = start("late", 9)
        assert slow["state"] == "unknown"
        args = dict(subscription=sub, execution=slow["executionId"])
        assert late.wait(8)
        assert agent_calls(svc, user, "verify", args)["dispatch"] == "unknown"
        assert agent_calls(svc, user, "results", args) == []
        agent_calls(svc, user, "cancel", args, "409")
        code, body = svc.call(
            api + "/executions/" + args["execution"] + "/cancellations",
            "POST",
            dict(subscriptionId=sub, deliveryOnly=False),
            user,
        )
        assert code == 409 and body["errorCode"] == "CANCELLATION_UNSUPPORTED"
        assert agent_calls(svc, user, "start", run_args("late", 9)) == slow
        assert agent_calls(svc, user, "status", args)["cancellation"] == "NONE"
        assert len(posts) == 3
        print(
            "PASS late n8n response, unknown without duplicate dispatch, unsupported cancellation"
        )


if __name__ == "__main__":
    if "TEST_N8N_BASE" in os.environ:
        exercise(
            os.environ["TEST_N8N_BASE"],
            os.environ["TEST_N8N_HANDLER"],
            os.environ["TEST_N8N_TOKEN"],
            os.environ["TEST_N8N_REVISION"],
        )
    else:
        from n8n_fixture import local_n8n

        with local_n8n() as settings:
            exercise(*settings)
