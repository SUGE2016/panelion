import json
import os
import stat
import subprocess
import sys
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from kanban_cli.cli import main  # noqa: E402
from kanban_cli.mcp import _read, _write  # noqa: E402


class State:
    def __init__(self):
        self.sse_go = threading.Event()
        self.posted = {}
        self.placed = []
        self.bound = []
        self.published = []


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        return

    def do_GET(self):
        if not self._auth():
            return
        path = self.path.split("?", 1)[0]
        if path.endswith("/app/list"):
            return self._json({"code": 0, "result": [{"id": "app-1", "name": "演示"}]})
        if path.endswith("/pages"):
            return self._json({"code": 0, "result": [{"id": "page-1", "name": "首页", "appId": "app-1"}]})
        if path.endswith("/widgets"):
            return self._json({"code": 0, "result": [{
                "name": "基础",
                "componentData": [{"id": "cat-btn", "name": "按钮", "componentName": "Button"}],
            }]})
        if path.endswith("/handlers"):
            return self._json({"code": 0, "result": [{"name": "flow-a", "title": "流程 A", "source": "workflow"}]})
        if path.endswith("/panels"):
            return self._json({"code": 0, "result": [
                {"id": "panel-back", "name": "后台", "code": "root_back", "extensions": {"isVirtual": True}},
                {"id": "panel-leaf", "name": "槽位", "code": "leaf", "extensions": {}},
            ]})
        if path.endswith("/app/event"):
            return self._json({"code": 0, "result": self.server.state.bound})
        if path.endswith("/realtime/stream"):
            return self._sse()
        self._json({"code": -1, "message": "未实现 " + path}, status=404)

    def do_POST(self):
        body = self._body()
        path = self.path.split("?", 1)[0]
        if path.endswith("/auth/login"):
            if body.get("username") == "admin" and body.get("password") == "secret":
                return self._json({"code": 0, "result": {
                    "access_token": "test-token",
                    "username": "admin",
                    "user_id": "u1",
                    "token_type": "Bearer",
                }})
            return self._json({"code": -1, "message": "用户名或密码错误"})
        if not self._auth():
            return
        if path.endswith("/app") and not path.endswith("/publishApp") and not path.endswith("/app/event"):
            return self._json({"code": 0, "result": {"id": "app-new", "name": body.get("name")}})
        if path.endswith("/pages"):
            return self._json({"code": 0, "result": {"id": "page-new", "name": body.get("name"), "appId": body.get("appId")}})
        if path.endswith("/widgets/event"):
            self.server.state.posted = body
            self.server.state.sse_go.set()
            return self._json({"code": 0, "result": "OK"})
        if path.endswith("/widgets"):
            placed = {"id": "inst-1", "widgetId": body.get("widgetId"), "panelId": body.get("panelId")}
            self.server.state.placed.append(placed)
            return self._json({"code": 0, "result": placed})
        if path.endswith("/app/event"):
            saved = {"id": "route-1", "eventName": body.get("eventName"), "handler": body.get("handler"), "target": body.get("target")}
            self.server.state.bound.append(saved)
            return self._json({"code": 0, "result": saved})
        if path.endswith("/publishApp"):
            self.server.state.published.append(body.get("id"))
            return self._json({"code": 0, "result": {"id": body.get("id"), "releaseVersion": 1}})
        if path.endswith("/auth/logout"):
            return self._json({"code": 0, "result": None})
        self._json({"code": -1, "message": "未实现 " + path}, status=404)

    def do_PUT(self):
        if not self._auth():
            return
        body = self._body()
        if self.path.split("?", 1)[0].endswith("/widgets"):
            return self._json({"code": 0, "result": {
                "id": body.get("widgetId"),
                "panelId": body.get("panelId"),
                "data": body.get("data"),
            }})
        self._json({"code": -1, "message": "未实现"}, status=404)

    def _sse(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-cache")
        self.end_headers()
        self.wfile.write(b"event: status\ndata: {\"type\":\"status\"}\n\n")
        self.wfile.flush()
        if not self.server.state.sse_go.wait(5):
            return
        posted = self.server.state.posted
        payload = {
            "instanceId": posted.get("instanceId"),
            "eventName": "done",
            "appId": posted.get("target", {}).get("appId"),
            "data": {"ok": True},
        }
        self.wfile.write(b"event: message\ndata: " + json.dumps(payload).encode() + b"\n\n")
        self.wfile.flush()

    def _auth(self):
        header = self.headers.get("Authorization") or ""
        if header == "Bearer test-token":
            return True
        self._json({"code": -403, "message": "未登录"}, status=401)
        return False

    def _body(self):
        length = int(self.headers.get("Content-Length") or "0")
        if length <= 0:
            return {}
        return json.loads(self.rfile.read(length).decode("utf-8"))

    def _json(self, payload, status=200):
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)


class FlowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.state = State()
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        cls.httpd.state = cls.state
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()
        cls.base = "http://127.0.0.1:%s/flexible-kanban" % cls.port

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.httpd.server_close()

    def setUp(self):
        self.config = self._config_dir()
        os.environ["KANBAN_CONFIG"] = self.config
        os.environ.pop("KANBAN_TOKEN", None)
        os.environ.pop("KANBAN_BASE", None)
        self.state.sse_go.clear()
        self.state.posted = {}

    def _config_dir(self):
        import tempfile
        return tempfile.mkdtemp(prefix="kanban-cli-")

    def test_login_saves_token_not_password(self):
        saved_login = _capture(["login", "--base", self.base, "--username", "admin", "--password", "secret"])
        self.assertEqual(saved_login["username"], "admin")
        token = Path(self.config) / "token"
        self.assertEqual(stat.S_IMODE(token.stat().st_mode), 0o600)
        saved = json.loads(token.read_text(encoding="utf-8"))
        self.assertEqual(saved["access_token"], "test-token")
        self.assertNotIn("password", saved)
        self.assertNotIn("secret", json.dumps(saved))

    def test_layout_publish_and_trigger(self):
        self.assertEqual(_capture(["login", "--base", self.base, "--username", "admin", "--password", "secret"])["username"], "admin")
        apps = _capture(["apps"])
        self.assertEqual(apps[0]["id"], "app-1")
        created = _capture(["app", "create", "--name", "训练"])
        self.assertEqual(created["id"], "app-new")
        page = _capture(["page", "create", "--app", "app-new", "--name", "首页"])
        placed = _capture(["place", "--page", page["id"], "--widget", "Button", "--listen-event", "score"])
        self.assertEqual(placed["id"], "inst-1")
        self.assertEqual(placed["panelId"], "panel-leaf")
        self.assertEqual(placed["data"]["listenEvent"], "score")
        bound = _capture(["bind", "--app", "app-new", "--page", page["id"], "--widget", "inst-1", "--event", "click", "--handler", "flow-a"])
        self.assertEqual(bound["handler"], "flow-a")
        published = _capture(["publish", "--app", "app-new"])
        self.assertEqual(published["releaseVersion"], 1)
        triggered = _capture(["trigger", "--app", "app-new", "--page", page["id"], "--widget", "inst-1", "--event", "click", "--timeout", "3"])
        self.assertEqual(triggered["accepted"], "OK")
        self.assertEqual(triggered["callback"]["data"]["ok"], True)
        self.assertEqual(triggered["callback"]["instanceId"], self.state.posted["instanceId"])

    def test_mcp_lists_apps(self):
        self.assertEqual(_capture(["login", "--base", self.base, "--username", "admin", "--password", "secret"])["username"], "admin")
        env = os.environ.copy()
        env["KANBAN_CONFIG"] = self.config
        proc = subprocess.Popen(
            [sys.executable, str(ROOT / "kanban"), "mcp"],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            env=env,
        )
        _write(proc.stdin, {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}})
        _write(proc.stdin, {"jsonrpc": "2.0", "method": "notifications/initialized"})
        _write(proc.stdin, {"jsonrpc": "2.0", "id": 2, "method": "tools/list"})
        _write(proc.stdin, {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "apps", "arguments": {}}})
        init = _read(proc.stdout)
        tools = _read(proc.stdout)
        called = _read(proc.stdout)
        proc.stdin.close()
        proc.wait(timeout=3)
        proc.stdout.close()
        proc.stderr.close()
        self.assertEqual(init["result"]["serverInfo"]["name"], "kanban")
        names = [item["name"] for item in tools["result"]["tools"]]
        self.assertIn("trigger", names)
        self.assertNotIn("login", names)
        text = called["result"]["content"][0]["text"]
        self.assertIn("app-1", text)
        self.assertFalse(called["result"]["isError"])

    def test_mcp_without_token(self):
        env = os.environ.copy()
        env["KANBAN_CONFIG"] = self.config
        env.pop("KANBAN_TOKEN", None)
        proc = subprocess.Popen(
            [sys.executable, str(ROOT / "kanban"), "mcp"],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            env=env,
        )
        _write(proc.stdin, {"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": "apps", "arguments": {}}})
        called = _read(proc.stdout)
        proc.stdin.close()
        proc.wait(timeout=3)
        proc.stdout.close()
        proc.stderr.close()
        self.assertTrue(called["result"]["isError"])
        self.assertIn("未登录", called["result"]["content"][0]["text"])


def _capture(argv):
    from io import StringIO
    stdout = StringIO()
    old = sys.stdout
    sys.stdout = stdout
    try:
        code = main(argv)
    finally:
        sys.stdout = old
    if code != 0:
        raise AssertionError("exit %s for %s" % (code, argv))
    return json.loads(stdout.getvalue())


if __name__ == "__main__":
    unittest.main()
