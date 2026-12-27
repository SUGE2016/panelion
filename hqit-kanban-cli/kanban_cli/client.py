import json
import os
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path


DEFAULT_BASE = "http://127.0.0.1:8010/flexible-kanban"
LOCAL_HOSTS = {"127.0.0.1", "localhost", "::1"}


class KanbanError(Exception):
    def __init__(self, message, code=None):
        super().__init__(message)
        self.code = code


def token_path():
    root = os.environ.get("KANBAN_CONFIG")
    if root:
        return Path(root) / "token"
    return Path.home() / ".config" / "kanban" / "token"


def load_session():
    path = token_path()
    saved = {}
    if path.is_file():
        saved = json.loads(path.read_text(encoding="utf-8"))
    base = os.environ.get("KANBAN_BASE") or saved.get("base") or DEFAULT_BASE
    explicit_token = os.environ.get("KANBAN_TOKEN")
    if (
        not explicit_token
        and saved.get("access_token")
        and base.rstrip("/") != saved.get("base", "").rstrip("/")
    ):
        raise KanbanError("服务地址已变化，请重新登录或显式设置 KANBAN_TOKEN")
    token = explicit_token or saved.get("access_token") or ""
    if not token:
        raise KanbanError("未登录。先执行 kanban login，或设置 KANBAN_TOKEN")
    return {"base": base.rstrip("/"), "access_token": token, "username": saved.get("username") or ""}


def save_session(session):
    path = token_path()
    path.parent.mkdir(parents=True, exist_ok=True)
    path.parent.chmod(0o700)
    body = {
        "base": session["base"].rstrip("/"),
        "access_token": session["access_token"],
        "username": session.get("username") or "",
        "user_id": session.get("user_id") or "",
    }
    path.write_text(json.dumps(body, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    path.chmod(0o600)


def clear_session():
    path = token_path()
    if path.is_file():
        path.unlink()


class KanbanClient:
    def __init__(self, base, token):
        self.base = base.rstrip("/")
        self.token = token

    def request(self, method, path, query=None, body=None, timeout=30):
        status, payload, _raw = self._exchange(method, path, query=query, body=body, timeout=timeout)
        if path.startswith("/api/v2/workflow/") and 200 <= status < 300:
            return payload
        return self._unwrap(status, payload)

    def api(self, method, path, query=None, data=None):
        """JSON escape hatch for service features not yet covered by named commands."""
        if not isinstance(method, str) or method not in {"GET", "POST", "PUT", "DELETE"}:
            raise KanbanError("Unsupported HTTP method")
        if not isinstance(path, str):
            raise KanbanError("path must be a string")
        parsed = urllib.parse.urlsplit(path)
        decoded = urllib.parse.unquote(path)
        if (not path.startswith("/") or path.startswith("//") or parsed.scheme
                or parsed.netloc or parsed.query or parsed.fragment or "\\" in decoded
                or any(part in {".", ".."} for part in decoded.split("/"))):
            raise KanbanError("Use a service-relative path without query or traversal")
        if query is not None and not isinstance(query, dict):
            raise KanbanError("query must be an object")
        return self.request(method, path, query=query, body=data)

    def apps(self, name="", app_type="", size=200):
        return self._rows(self.request("GET", "/app/list", query={
            "isRemoved": "false",
            "isRelease": "false",
            "type": "0",
            "name": name,
            "appType": app_type,
            "size": size,
            "page": 0,
        }))

    def pages(self, app_id, name="", size=200):
        return self._rows(self.request("GET", "/pages", query={
            "isRemove": "false",
            "disableSelect": "false",
            "name": name,
            "appId": app_id,
            "type": "0",
            "size": size,
            "page": 0,
        }))

    def widgets(self):
        groups = self.request("GET", "/widgets") or []
        rows = []
        for group in groups:
            if not isinstance(group, dict):
                continue
            for item in group.get("componentData") or []:
                if not isinstance(item, dict):
                    continue
                rows.append({
                    "id": item.get("id"),
                    "name": item.get("name"),
                    "componentName": item.get("componentName"),
                    "group": group.get("name"),
                })
        return rows

    def handlers(self):
        return self.request("GET", "/handlers") or []

    def events(self, app_id, page_id, widget_id="", event_name="", size=200):
        return self._rows(self.request("GET", "/app/event", query={
            "appId": app_id,
            "pageId": page_id,
            "widgetId": widget_id,
            "eventName": event_name,
            "size": size,
            "page": 0,
        }))

    def panels(self, page_id):
        result = self.request("GET", "/panels", query={
            "type": "0",
            "view": "list",
            "id": page_id,
            "idType": "page",
        })
        return result if isinstance(result, list) else []

    def create_app(self, name, app_type="", comment=""):
        return self.request("POST", "/app", body={
            "name": name,
            "appType": app_type,
            "comment": comment,
            "stats": {},
        })

    def create_page(self, app_id, name, title=""):
        return self.request("POST", "/pages", body={
            "appId": app_id,
            "name": name,
            "title": title or name,
            "path": name,
            "disabled": False,
            "styles": {},
            "options": {},
            "navcomponent": {},
        })

    def place(self, page_id, widget, panel_id="", listen_event="", listen=""):
        catalog = self._resolve_widget(widget)
        panel = panel_id or self._leaf_panel(page_id)
        created = self.request("POST", "/widgets", body={
            "widgetId": catalog["id"],
            "panelId": panel,
            "index": 0,
            "widgetName": None,
            "data": {},
        })
        instance_id = created.get("id") if isinstance(created, dict) else None
        if not instance_id:
            raise KanbanError("放置元件后没有返回实例 id")
        if listen_event or listen:
            updated = self.listen(instance_id, panel, listen_event, listen)
            if isinstance(updated, dict):
                updated.setdefault("id", instance_id)
                created = updated
        if isinstance(created, dict):
            created["panelId"] = panel
            created["catalogId"] = catalog["id"]
            created["id"] = instance_id
        return created

    def listen(self, instance_id, panel_id, listen_event, listen=""):
        return self.request("PUT", "/widgets", body={
            "widgetId": instance_id,
            "panelId": panel_id,
            "index": 0,
            "data": {"listenEvent": listen_event, "listen": listen},
        })

    def bind(self, app_id, page_id, widget_id, event, handler, data=None):
        return self.request("POST", "/app/event", body={
            "eventName": event,
            "handler": handler,
            "enabled": True,
            "target": {"appId": app_id, "pageId": page_id, "widgetId": widget_id},
            "data": data or {},
        })

    def publish(self, app_id):
        return self.request("POST", "/app/publishApp", body={"id": app_id})

    def trigger(self, app_id, page_id, widget_id, event, data=None, timeout=8):
        instance_id = str(uuid.uuid4())
        body = {
            "timestamp": int(time.time() * 1000),
            "eventName": event,
            "eventId": str(uuid.uuid4()),
            "instanceId": instance_id,
            "data": data or {},
            "target": {"appId": app_id, "pageId": page_id, "widgetId": widget_id},
        }
        callback = {}
        error = {}
        ready = threading.Event()
        done = threading.Event()

        def watch():
            try:
                status, _payload, resp = self._exchange("GET", "/realtime/stream", timeout=max(timeout, 1) + 5, stream=True)
                if status != 200:
                    error["message"] = "SSE 连接失败: %s" % status
                    return
                ready.set()
                try:
                    callback["payload"] = _read_sse(resp, instance_id, timeout)
                finally:
                    resp.close()
            except Exception as exc:
                error["message"] = str(exc)
            finally:
                ready.set()
                done.set()

        thread = threading.Thread(target=watch, daemon=True)
        thread.start()
        if not ready.wait(5):
            raise KanbanError(error.get("message") or "SSE 未连上")
        if error.get("message"):
            raise KanbanError(error["message"])
        accepted = self.request("POST", "/widgets/event", body=body)
        done.wait(timeout + 1)
        return {"accepted": accepted, "callback": callback.get("payload")}

    def _resolve_widget(self, widget):
        rows = self.widgets()
        for row in rows:
            if row.get("id") == widget:
                return row
        for row in rows:
            if widget in (row.get("name"), row.get("componentName")):
                return row
        raise KanbanError("元件目录里没有 %s" % widget)

    def _leaf_panel(self, page_id):
        leaves = []
        for panel in self.panels(page_id):
            if not isinstance(panel, dict):
                continue
            ext = panel.get("extensions") or {}
            name = panel.get("name") or ""
            code = panel.get("code") or ""
            if ext.get("isVirtual") or name == "后台" or code.endswith("_back"):
                continue
            if panel.get("children"):
                continue
            leaves.append(panel)
        named = [panel for panel in leaves if panel.get("name") == "槽位"]
        chosen = (named or leaves)
        if not chosen or not chosen[0].get("id"):
            raise KanbanError("页面没有可放置的槽位")
        return chosen[0]["id"]

    def _rows(self, result):
        if isinstance(result, list):
            return result
        if isinstance(result, dict):
            for key in ("content", "list", "records"):
                if isinstance(result.get(key), list):
                    return result[key]
        return []

    def _unwrap(self, status, payload):
        if not isinstance(payload, dict) or "code" not in payload:
            raise KanbanError("看板返回异常 HTTP %s" % status)
        code = payload.get("code")
        if code not in (0, "0"):
            raise KanbanError(payload.get("message") or "请求失败", code=code)
        return payload.get("result")

    def _exchange(self, method, path, query=None, body=None, timeout=30, stream=False):
        url = self.base + path
        if query:
            pairs = [(key, value) for key, value in query.items() if value is not None and value != ""]
            if pairs:
                url += "?" + urllib.parse.urlencode(pairs)
        data = None
        headers = {"Accept": "application/json"}
        if self.token:
            headers["Authorization"] = "Bearer " + self.token
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        request = urllib.request.Request(url, data=data, headers=headers, method=method)
        opener = _opener(url)
        try:
            response = opener.open(request, timeout=timeout)
        except urllib.error.HTTPError as exc:
            raw = exc.read().decode("utf-8", errors="replace")
            try:
                payload = json.loads(raw) if raw else {}
            except json.JSONDecodeError:
                payload = {}
            if path.startswith("/api/v2/workflow/"):
                code = payload.get("errorCode") if isinstance(payload, dict) else None
                if not isinstance(code, str) or not code.isidentifier() or not code.isupper() or len(code) > 64:
                    code = "HTTP_%s" % exc.code
                raise KanbanError("HTTP %s %s" % (exc.code, code), code=code) from exc
            if isinstance(payload, dict) and "code" in payload:
                return exc.code, payload, None
            raise KanbanError("HTTP %s %s" % (exc.code, raw[:200] or exc.reason)) from exc
        except (urllib.error.URLError, OSError) as exc:
            raise KanbanError("无法连接看板服务") from exc
        if stream:
            return response.status, None, response
        try:
            raw_text = response.read().decode("utf-8", errors="replace")
        finally:
            response.close()
        try:
            payload = json.loads(raw_text) if raw_text else {}
        except json.JSONDecodeError as exc:
            raise KanbanError("看板返回的不是 JSON") from exc
        return response.status, payload, None


def login(base, username, password):
    client = KanbanClient(base, "")
    result = client.request("POST", "/auth/login", body={"username": username, "password": password})
    if not isinstance(result, dict):
        raise KanbanError("登录没有返回 token")
    token = result.get("access_token") or result.get("token") or ""
    if not token:
        raise KanbanError("登录没有返回 token")
    session = {
        "base": base.rstrip("/"),
        "access_token": token,
        "username": result.get("username") or username,
        "user_id": result.get("user_id") or "",
    }
    save_session(session)
    return {"base": session["base"], "username": session["username"], "user_id": session["user_id"]}


def logout(client):
    try:
        client.request("POST", "/auth/logout")
    finally:
        clear_session()


class SameOriginRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        def origin(url):
            parsed = urllib.parse.urlsplit(url)
            port = parsed.port or (443 if parsed.scheme == "https" else 80)
            return parsed.scheme.lower(), parsed.hostname, port
        if origin(req.full_url) != origin(newurl):
            raise KanbanError("拒绝跨服务重定向，请使用目标服务地址重新登录")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _opener(url):
    host = urllib.parse.urlparse(url).hostname
    if host in LOCAL_HOSTS:
        return urllib.request.build_opener(urllib.request.ProxyHandler({}), SameOriginRedirect())
    return urllib.request.build_opener(SameOriginRedirect())


def _read_sse(response, instance_id, timeout):
    deadline = time.time() + timeout
    event_name = "message"
    data_lines = []
    sock = _socket_of(response)
    if sock is not None:
        sock.settimeout(1)
    while time.time() < deadline:
        try:
            line = response.fp.readline()
        except (TimeoutError, OSError):
            continue
        if line == b"":
            break
        text = line.decode("utf-8", errors="replace").rstrip("\r\n")
        if text == "":
            if event_name == "message" and data_lines:
                raw = "\n".join(data_lines)
                data_lines = []
                try:
                    payload = json.loads(raw)
                except json.JSONDecodeError:
                    event_name = "message"
                    continue
                if isinstance(payload, dict) and payload.get("instanceId") == instance_id:
                    return payload
            event_name = "message"
            data_lines = []
            continue
        if text.startswith(":"):
            continue
        if text.startswith("event:"):
            event_name = text[6:].strip()
            continue
        if text.startswith("data:"):
            data_lines.append(text[5:].lstrip())
    return None


def _socket_of(response):
    raw = getattr(getattr(response, "fp", None), "raw", None)
    sock = getattr(raw, "_sock", None)
    if sock is None:
        sock = getattr(raw, "sock", None)
    return sock
