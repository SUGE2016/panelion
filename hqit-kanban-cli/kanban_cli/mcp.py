import json
import sys

from kanban_cli import __version__, workflow
from kanban_cli.client import KanbanClient, KanbanError, load_session


def serve(stdin=None, stdout=None):
    reader = stdin if stdin is not None else sys.stdin.buffer
    writer = stdout if stdout is not None else sys.stdout.buffer
    while True:
        message = _read(reader)
        if message is None:
            return
        response = _handle(message)
        if response is not None:
            _write(writer, response)


def _handle(message):
    method = message.get("method")
    msg_id = message.get("id")
    if method and msg_id is None:
        return None
    if method == "initialize":
        params = message.get("params") or {}
        version = params.get("protocolVersion") or "2024-11-05"
        if version not in ("2024-11-05", "2025-03-26", "2025-06-18"):
            version = "2024-11-05"
        return _result(msg_id, {
            "protocolVersion": version,
            "capabilities": {"tools": {}},
            "serverInfo": {"name": "kanban", "version": __version__},
        })
    if method == "ping":
        return _result(msg_id, {})
    if method == "tools/list":
        return _result(msg_id, {"tools": _tools()})
    if method == "tools/call":
        params = message.get("params") or {}
        return _result(msg_id, _call(params.get("name") or "", params.get("arguments") or {}))
    if msg_id is None:
        return None
    return _error(msg_id, -32601, "未知方法")


def _call(name, arguments):
    if not isinstance(arguments, dict):
        return _tool_error("工具参数必须是对象")
    spec = {item["name"]: item for item in _tools()}
    if name not in spec:
        return _tool_error("未知工具 %s" % name)
    try:
        session = load_session()
        client = KanbanClient(session["base"], session["access_token"])
        result = _dispatch(client, name, arguments)
    except KanbanError as exc:
        return _tool_error(str(exc))
    except KeyError as exc:
        return _tool_error("缺少参数 %s" % exc)
    except json.JSONDecodeError:
        return _tool_error("data 不是 JSON")
    except (ValueError, TypeError):
        return _tool_error("工具参数类型或数值无效")
    return {
        "content": [{"type": "text", "text": json.dumps(result, ensure_ascii=False, indent=2)}],
        "isError": False,
    }


def _dispatch(client, name, args):
    if name.startswith("workflow_"):
        return workflow.call(client, name[len("workflow_"):], args)
    if name == "api":
        return client.api(args["method"], args["path"], args.get("query"), args.get("data"))
    if name == "apps":
        return client.apps(name=args.get("name") or "", app_type=args.get("type") or "")
    if name == "pages":
        return client.pages(args["app"])
    if name == "widgets":
        return client.widgets()
    if name == "handlers":
        return client.handlers()
    if name == "events":
        return client.events(args["app"], args["page"])
    if name == "app_create":
        return client.create_app(args["name"], app_type=args.get("type") or "", comment=args.get("comment") or "")
    if name == "page_create":
        return client.create_page(args["app"], args["name"], title=args.get("title") or "")
    if name == "place":
        return client.place(
            args["page"], args["widget"],
            panel_id=args.get("panel") or "",
            listen_event=args.get("listenEvent") or "",
            listen=args.get("listen") or "",
        )
    if name == "listen":
        return client.listen(args["widget"], args["panel"], args["listenEvent"], args.get("listen") or "")
    if name == "bind":
        data = args.get("data") or {}
        if isinstance(data, str):
            data = json.loads(data) if data else {}
        return client.bind(args["app"], args["page"], args["widget"], args["event"], args["handler"], data)
    if name == "publish":
        return client.publish(args["app"])
    if name == "trigger":
        data = args.get("data") or {}
        if isinstance(data, str):
            data = json.loads(data) if data else {}
        timeout = args.get("timeout")
        return client.trigger(
            args["app"], args["page"], args["widget"], args["event"], data,
            timeout=8 if timeout is None else float(timeout),
        )
    return _tool_error("未知工具 %s" % name)


def _tools():
    scoped = []
    for key, (description, required, optional) in workflow.OPERATIONS.items():
        fields = {name: {"type": workflow.TYPES.get(name, "string")} for name in required + optional}
        spec = _tool("workflow_" + key, description, fields, list(required))
        spec["inputSchema"]["additionalProperties"] = False
        scoped.append(spec)
    return scoped + [
        _tool("api", "调用当前服务 JSON API：配置页面、布局、元件及启用应用", {
            "method": {"type": "string", "enum": ["GET", "POST", "PUT", "DELETE"]},
            "path": _str("服务内路径，不含查询参数或来源"),
            "query": {"type": "object"},
            "data": {"description": "请求体 JSON"},
        }, ["method", "path"]),
        _tool("apps", "列出应用", {"name": _str("名称过滤"), "type": _str("appType 过滤")}),
        _tool("pages", "列出应用下的页面", {"app": _str("应用 id", required=True)}, ["app"]),
        _tool("widgets", "列出元件目录"),
        _tool("handlers", "列出处理器目录"),
        _tool("events", "列出页面事件绑定", {
            "app": _str("应用 id", required=True),
            "page": _str("页面 id", required=True),
        }, ["app", "page"]),
        _tool("app_create", "创建应用", {
            "name": _str("名称", required=True),
            "type": _str("appType"),
            "comment": _str("备注"),
        }, ["name"]),
        _tool("page_create", "创建页面", {
            "app": _str("应用 id", required=True),
            "name": _str("名称", required=True),
            "title": _str("标题"),
        }, ["app", "name"]),
        _tool("place", "把目录元件放到页面槽位", {
            "page": _str("页面 id", required=True),
            "widget": _str("目录 id、名称或 componentName", required=True),
            "panel": _str("槽位 id，空则用默认叶子槽位"),
            "listenEvent": _str("订阅广播名"),
            "listen": _str("显示别名"),
        }, ["page", "widget"]),
        _tool("listen", "设置元件实例的 listenEvent", {
            "widget": _str("实例 id", required=True),
            "panel": _str("槽位 id", required=True),
            "listenEvent": _str("订阅广播名", required=True),
            "listen": _str("显示别名"),
        }, ["widget", "panel", "listenEvent"]),
        _tool("bind", "把实例事件绑到已有 handler", {
            "app": _str("应用 id", required=True),
            "page": _str("页面 id", required=True),
            "widget": _str("实例 id", required=True),
            "event": _str("事件名，例如 click", required=True),
            "handler": _str("处理器 name", required=True),
            "data": {"type": "object", "description": "绑定参数"},
        }, ["app", "page", "widget", "event", "handler"]),
        _tool("publish", "发布应用", {"app": _str("应用 id", required=True)}, ["app"]),
        _tool("trigger", "触发已绑定事件并等待回调", {
            "app": _str("应用 id", required=True),
            "page": _str("页面 id", required=True),
            "widget": _str("实例 id", required=True),
            "event": _str("事件名", required=True),
            "data": {"type": "object", "description": "事件 data"},
            "timeout": {"type": "number", "description": "等待回调秒数"},
        }, ["app", "page", "widget", "event"]),
    ]


def _tool(name, description, props=None, required=None):
    return {
        "name": name,
        "description": description,
        "inputSchema": {
            "type": "object",
            "properties": props or {},
            "required": required or [],
        },
    }


def _str(description, required=False):
    del required
    return {"type": "string", "description": description}


def _tool_error(text):
    return {"content": [{"type": "text", "text": text}], "isError": True}


def _result(msg_id, result):
    return {"jsonrpc": "2.0", "id": msg_id, "result": result}


def _error(msg_id, code, message):
    return {"jsonrpc": "2.0", "id": msg_id, "error": {"code": code, "message": message}}


def _read(reader):
    headers = {}
    while True:
        line = reader.readline()
        if line == b"":
            return None
        if line.startswith(b"{"):
            return json.loads(line.decode("utf-8"))
        if line in (b"\r\n", b"\n"):
            break
        if b":" not in line:
            continue
        key, value = line.decode("utf-8").split(":", 1)
        headers[key.strip().lower()] = value.strip()
    length = int(headers.get("content-length") or "0")
    if length <= 0:
        return None
    body = reader.read(length)
    if len(body) < length:
        return None
    return json.loads(body.decode("utf-8"))


def _write(writer, message):
    raw = json.dumps(message, ensure_ascii=False).encode("utf-8")
    writer.write(("Content-Length: %s\r\n\r\n" % len(raw)).encode("ascii"))
    writer.write(raw)
    writer.flush()
