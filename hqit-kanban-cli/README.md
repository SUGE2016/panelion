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
