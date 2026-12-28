"""CLI and MCP share the same named operations. The service owns permissions and routing."""

import json
import re

from kanban_cli.client import KanbanError

ROOT = "/api/v2/workflow"
# Description, required arguments, optional arguments.
OPERATIONS = {
    "approval": ("查看发布或回滚申请", ("app", "approval"), ()),
    "approve": ("批准指定版本", ("app", "approval", "revision", "digest"), ()),
    "reject": ("拒绝指定版本", ("app", "approval", "revision", "digest"), ()),
    "create": ("创建应用草稿或恢复原回执", ("request", "data"), ()),
    "page": ("新建页面并返回默认槽位", ("app", "revision", "request", "data"), ()),
    "place": ("放置元件", ("app", "revision", "request", "data"), ()),
    "configure": ("配置元件实例", ("app", "revision", "request", "data"), ()),
    "bind": ("创建或更新事件绑定", ("app", "revision", "request", "data"), ()),
    "validate": ("校验草稿或指定发布快照", ("app", "revision"), ("previous",)),
    "publish": ("发布已校验的草稿", ("app", "revision", "digest", "request"), ()),
    "releases": ("查看可恢复的发布版本", ("app",), ("cursor",)),
    "rollback": (
        "按指定快照创建新发布版本",
        ("app", "revision", "previous", "digest", "request"),
        (),
    ),
    "drafts": ("发现草稿元件和未绑定事件", (), ("app", "page", "revision", "cursor", "limit")),
    "preview": ("在独立测试环境试运行草稿绑定", ("app", "page", "binding", "revision", "data"), ()),
    "targets": ("发现可编排的应用、页面和绑定", (), ("app", "page", "revision", "cursor", "limit")),
    "handlers": ("查看应用获准使用的操作与引擎能力", ("app",), ()),
    "subscribe": ("为当前会话订阅发布页面", ("app", "page"), ()),
    "start": ("用请求键执行已发布绑定", ("subscription", "binding", "request", "data"), ()),
    "lookup": ("按请求键查找原执行，不重发", ("subscription", "request"), ()),
    "status": ("查看受理和业务结果状态", ("subscription", "execution"), ()),
    "results": ("读取当前订阅的回执", ("subscription", "execution"), ("after",)),
    "verify": ("向原引擎核实启动结果", ("subscription", "execution"), ()),
    "cancel": (
        "请求取消，deliveryOnly 仅停止回执",
        ("subscription", "execution"),
        ("deliveryOnly",),
    ),
    "unsubscribe": ("关闭当前订阅", ("subscription",), ()),
}
TYPES = {
    "previous": "integer",
    "data": "object",
    "deliveryOnly": "boolean",
    "limit": "integer",
    "cursor": "integer",
    "after": "integer",
}


def add_parser(commands):
    actions = commands.add_parser("workflow", help="工作流和定向回执").add_subparsers(
        dest="operation", required=True
    )
    for key, (description, required, optional) in OPERATIONS.items():
        parser = actions.add_parser(key, help=description)
        for name in required + optional:
            if name == "deliveryOnly":
                parser.add_argument("--delivery-only", action="store_true", dest=name)
            else:
                convert = int if TYPES.get(name) == "integer" else str
                parser.add_argument("--" + name, type=convert, required=name in required)


def from_cli(client, args):
    options = {
        k: v for k, v in vars(args).items() if k not in ("cmd", "operation") and v is not None
    }
    if "data" in options:
        options["data"] = json.loads(options["data"])
    return call(client, args.operation, options)


def call(client, operation, args):
    _, required, optional = OPERATIONS[operation]
    if set(required) - args.keys() or args.keys() - set(required + optional):
        raise KanbanError("工作流参数缺失或未声明")
    for name, value in args.items():
        kind = TYPES.get(name, "string")
        if kind == "string" and (not isinstance(value, str) or not value.strip()):
            raise KanbanError("流程标识不能为空")
        if kind == "integer" and (type(value) is not int or value < 0):
            raise KanbanError("游标和数量须为非负整数")
        if kind == "object" and not isinstance(value, dict):
            raise KanbanError("流程输入须为 JSON 对象")
        if kind == "boolean" and not isinstance(value, bool):
            raise KanbanError("deliveryOnly 须为布尔值")
    for name in ("app", "execution", "subscription"):
        if name in args and not re.fullmatch(r"[A-Za-z0-9_-]{1,256}", args[name]):
            raise KanbanError("流程路径标识无效")

    app, page, sub = args.get("app"), args.get("page"), args.get("subscription")
    if operation in ("create", "page", "place", "configure", "bind"):
        change = {"operation": operation, "idempotencyKey": args["request"], "data": args["data"]}
        if app:
            change.update(appId=app, expectedRevision=args["revision"])
        return client.api("POST", ROOT + "/changes", data=change)
    if operation == "approval":
        return client.api(
            "GET", ROOT + "/approvals", {"app-id": app, "approval-id": args["approval"]}
        )
    if operation in ("approve", "reject"):
        return client.api(
            "POST",
            ROOT + "/approvals",
            data={
                "appId": app,
                "approvalId": args["approval"],
                "expectedRevision": args["revision"],
                "validationDigest": args["digest"],
                "approved": operation == "approve",
            },
        )
    if operation == "handlers":
        return client.api("GET", "/api/v1/access/apps/" + app + "/handlers")
    if operation == "releases":
        return client.api(
            "GET", ROOT + "/releases", {"app-id": app, "cursor": args.get("cursor", 0)}
        )
    if operation in ("validate", "publish", "rollback"):
        endpoint = {"validate": "validations", "publish": "releases", "rollback": "rollbacks"}[
            operation
        ]
        payload = {"appId": app, "expectedRevision": args["revision"]}
        for key, field in (
            ("previous", "previousPublishedRevision"),
            ("digest", "validationDigest"),
            ("request", "idempotencyKey"),
        ):
            if key in args:
                payload[field] = args[key]
        return client.api("POST", ROOT + "/" + endpoint, data=payload)
    if operation == "preview":
        return client.api(
            "POST",
            ROOT + "/previews",
            data={
                "appId": app,
                "pageId": page,
                "bindingId": args["binding"],
                "expectedRevision": args["revision"],
                "data": args["data"],
            },
        )
    if operation in ("targets", "drafts"):
        query = (
            {"app-id": app, "page-id": page}
            if operation == "drafts"
            else {"appId": app, "pageId": page}
        )
        query.update({key: args[key] for key in ("revision", "cursor", "limit") if key in args})
        return client.api("GET", ROOT + "/" + operation, query)
    if operation == "subscribe":
        return client.api("POST", ROOT + "/subscriptions", data={"appId": app, "pageId": page})
    if operation == "unsubscribe":
        return client.api("DELETE", ROOT + "/subscriptions/" + sub)
    if operation == "start":
        return client.api(
            "POST",
            ROOT + "/requests",
            data={
                "subscriptionId": sub,
                "bindingId": args["binding"],
                "clientRequestId": args["request"],
                "data": args["data"],
            },
        )
    query = {"subscription-id": sub}
    if operation == "lookup":
        return client.api(
            "GET", ROOT + "/requests", {**query, "client-request-id": args["request"]}
        )
    path = ROOT + "/executions/" + args["execution"]
    if operation == "status":
        return client.api("GET", path, query)
    if operation == "results":
        return client.api(
            "GET", path + "/results", {"subscriptionId": sub, "after": args.get("after", 0)}
        )
    if operation == "verify":
        return client.api("POST", path + "/verifications", query)
    if operation == "cancel":
        return client.api(
            "POST",
            path + "/cancellations",
            data={"subscriptionId": sub, "deliveryOnly": args.get("deliveryOnly", False)},
        )
    raise KanbanError("未知工作流操作")
