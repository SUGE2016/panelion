# hqit-kanban-cli

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

切换 `KANBAN_BASE` 后须重新登录，或显式设置目标服务的 `KANBAN_TOKEN`。保存的令牌仅用于原服务地址；客户端拒绝跨来源重定向及 HTTPS 降级跳转。

## 完整应用编排

`app create`、`page create`、`place`、`bind` 和 `publish` 提供常用操作。`api` 命令及同名 MCP 工具补充页面布局、元件属性、目录注册、应用首页及启用配置。路径限定在当前服务内，查询参数与请求体分别传递。

```sh
python kanban api GET /pages --query '{"appId":"APP_ID","type":0}'
python kanban api PUT /widgets --data '{"widgetId":"INSTANCE_ID","panelId":"PANEL_ID","index":0,"data":{"listenEvent":"result"}}'
```

发布生成运行版本，启用控制 Viewer 可见性，两者分开操作。启用前先发布，再通过 `PUT /app` 设置 `isRelease: true`；应用更新需携带完整应用字段，先读取后修改，保留原有名称、首页和 stats 等配置。

MCP `api` 参数为 `method`、`path`、可选 `query` 和 `data`，直接使用 JSON 对象。实际三入口回归见 `scripts/test_authoring_flow.py`：新建应用、页面与元件目录、放置和配置、绑定事件、发布启用、修改后再次发布。文件上传仍使用服务的 multipart API，`api` 工具处理 JSON 请求。

## 运行已发布的工作流

CLI 的 `workflow <操作>` 与 MCP 的 `workflow_<操作>` 使用相同的服务端权限和请求标识。先通过 `targets` 读取目标页面和已发布绑定，通过 `handlers` 查看当前应用可见的引擎能力。以下示例使用已登录的同一会话，按响应替换应用、页面、绑定、订阅和执行 ID。

```sh
python kanban workflow targets --app APP_ID --page PAGE_ID
python kanban workflow handlers --app APP_ID
python kanban workflow subscribe --app APP_ID --page PAGE_ID
python kanban workflow start --subscription SUB_ID --binding BINDING_ID --request calculation-1 --data '{"quantity":7}'
python kanban workflow lookup --subscription SUB_ID --request calculation-1
python kanban workflow status --subscription SUB_ID --execution EXEC_ID
python kanban workflow results --subscription SUB_ID --execution EXEC_ID --after 0
python kanban workflow unsubscribe --subscription SUB_ID
```

每次新操作使用新的请求号。启动响应丢失时先用原请求号执行 `lookup`，启动状态不确定时可用 `verify --subscription SUB_ID --execution EXEC_ID` 查证。MCP 的 `data` 直接传 JSON 对象。

`cancel` 请求引擎取消执行。收到 `CANCELLATION_UNSUPPORTED` 时可明确选择 `--delivery-only`（MCP 为 `deliveryOnly: true`），这只停止回执，已派发的业务仍可能完成。
