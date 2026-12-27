import argparse
import getpass
import json
import sys

from kanban_cli import __version__, workflow
from kanban_cli.client import DEFAULT_BASE, KanbanError, KanbanClient, clear_session, load_session, login, logout
from kanban_cli.mcp import serve


def main(argv=None):
    parser = argparse.ArgumentParser(prog="kanban", description="柔性看板配置与触发。不改看板服务。")
    parser.add_argument("--version", action="version", version="kanban " + __version__)
    sub = parser.add_subparsers(dest="cmd", required=True)

    p = sub.add_parser("login", help="用现有账号登录，本机保存 Bearer")
    p.add_argument("--base", default=DEFAULT_BASE)
    p.add_argument("--username", required=True)
    p.add_argument("--password", default="")

    sub.add_parser("logout", help="作废当前 token 并删除本机文件")

    p = sub.add_parser("apps", help="应用列表")
    p.add_argument("--name", default="")
    p.add_argument("--type", default="")

    p = sub.add_parser("pages", help="页面列表")
    p.add_argument("--app", required=True)

    sub.add_parser("widgets", help="元件目录")
    sub.add_parser("handlers", help="处理器目录")

    p = sub.add_parser("events", help="页面上的事件绑定")
    p.add_argument("--app", required=True)
    p.add_argument("--page", required=True)

    p = sub.add_parser("app", help="应用")
    app_sub = p.add_subparsers(dest="app_cmd", required=True)
    c = app_sub.add_parser("create", help="创建应用")
    c.add_argument("--name", required=True)
    c.add_argument("--type", default="")
    c.add_argument("--comment", default="")

    p = sub.add_parser("page", help="页面")
    page_sub = p.add_subparsers(dest="page_cmd", required=True)
    c = page_sub.add_parser("create", help="创建页面")
    c.add_argument("--app", required=True)
    c.add_argument("--name", required=True)
    c.add_argument("--title", default="")

    p = sub.add_parser("place", help="把目录元件放到页面槽位")
    p.add_argument("--page", required=True)
    p.add_argument("--widget", required=True, help="目录 id、名称或 componentName")
    p.add_argument("--panel", default="")
    p.add_argument("--listen-event", default="")
    p.add_argument("--listen", default="")

    p = sub.add_parser("listen", help="设置实例的 listenEvent")
    p.add_argument("--widget", required=True, help="放置后返回的实例 id")
    p.add_argument("--panel", required=True)
    p.add_argument("--listen-event", required=True)
    p.add_argument("--listen", default="")

    p = sub.add_parser("bind", help="把按钮事件绑到已有 handler")
    p.add_argument("--app", required=True)
    p.add_argument("--page", required=True)
    p.add_argument("--widget", required=True, help="实例 id")
    p.add_argument("--event", required=True)
    p.add_argument("--handler", required=True)
    p.add_argument("--data", default="", help="绑定参数 JSON")

    p = sub.add_parser("publish", help="发布应用")
    p.add_argument("--app", required=True)

    p = sub.add_parser("trigger", help="触发已绑定的事件，并等待 SSE 回调")
    p.add_argument("--app", required=True)
    p.add_argument("--page", required=True)
    p.add_argument("--widget", required=True, help="实例 id")
    p.add_argument("--event", required=True)
    p.add_argument("--data", default="", help="事件 data JSON")
    p.add_argument("--timeout", type=float, default=8)

    p = sub.add_parser("api", help="调用当前服务的 JSON API（配置页面、布局、元件及启用应用）")
    p.add_argument("method", choices=["GET", "POST", "PUT", "DELETE"])
    p.add_argument("path", help="服务内绝对路径，例如 /pages")
    p.add_argument("--query", default="{}", help="查询参数 JSON 对象")
    p.add_argument("--data", default="null", help="请求体 JSON")

    workflow.add_parser(sub)
    sub.add_parser("mcp", help="stdio MCP，复用同一套命令。不提示登录")

    args = parser.parse_args(argv)
    try:
        if args.cmd == "mcp":
            serve()
            return 0
        result = _run(args)
    except KanbanError as exc:
        print(str(exc), file=sys.stderr)
        return 1
    except json.JSONDecodeError:
        print("--data 不是 JSON", file=sys.stderr)
        return 1
    if result is not None:
        print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


def _run(args):
    if args.cmd == "login":
        password = args.password or getpass.getpass("密码: ")
        return login(args.base, args.username, password)
    if args.cmd == "logout":
        try:
            logout(_client())
        except KanbanError:
            clear_session()
        return {"ok": True}
    client = _client()
    if args.cmd == "workflow":
        return workflow.from_cli(client, args)
    if args.cmd == "api":
        return client.api(args.method, args.path, json.loads(args.query), json.loads(args.data))
    if args.cmd == "apps":
        return client.apps(name=args.name, app_type=args.type)
    if args.cmd == "pages":
        return client.pages(args.app)
    if args.cmd == "widgets":
        return client.widgets()
    if args.cmd == "handlers":
        return client.handlers()
    if args.cmd == "events":
        return client.events(args.app, args.page)
    if args.cmd == "app":
        return client.create_app(args.name, app_type=args.type, comment=args.comment)
    if args.cmd == "page":
        return client.create_page(args.app, args.name, title=args.title)
    if args.cmd == "place":
        return client.place(args.page, args.widget, panel_id=args.panel, listen_event=args.listen_event, listen=args.listen)
    if args.cmd == "listen":
        return client.listen(args.widget, args.panel, args.listen_event, args.listen)
    if args.cmd == "bind":
        data = json.loads(args.data) if args.data else {}
        return client.bind(args.app, args.page, args.widget, args.event, args.handler, data)
    if args.cmd == "publish":
        return client.publish(args.app)
    if args.cmd == "trigger":
        data = json.loads(args.data) if args.data else {}
        return client.trigger(args.app, args.page, args.widget, args.event, data, timeout=args.timeout)
    raise KanbanError("未知命令")


def _client():
    session = load_session()
    return KanbanClient(session["base"], session["access_token"])
