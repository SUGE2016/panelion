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

## 中断后继续创建

`POST /api/v2/workflow/changes` 和下列 CLI、MCP 操作共享写入回执。每一步使用独立请求号，保存返回的 `appId`、`resourceId` 和 `revision`，页面回执还包含默认槽位 `panelId`。下一步使用上一步的版本。受控模式下创建应用需管理员，其余步骤需应用 read 和 edit 权限。

```sh
python kanban workflow create --request demo-app --data '{"name":"数量计算"}'
python kanban workflow page --app APP --revision REV1 --request overview --data '{"name":"总览"}'
python kanban workflow place --app APP --revision REV2 --request input --data '{"panelId":"PANEL","widgetId":"CATALOG_ID","index":0}'
python kanban workflow configure --app APP --revision REV3 --request caption --data '{"panelId":"PANEL","widgetId":"INSTANCE_ID","index":0,"data":{"caption":"数量"}}'
python kanban workflow bind --app APP --revision REV4 --request changed --data '{"pageId":"PAGE","widgetId":"INSTANCE_ID","eventName":"change","handler":"refresh","data":{}}'
```

重启或响应丢失后，原账号使用同一请求号、相同参数和原版本重试，取回该步成功时的回执。新写入前通过 `drafts` 核对当前版本。请求号按账号、操作和应用区分，同号换参数、旧版本新写入均返回 409。修改已有绑定时在 data 顶层传入原绑定 id。旧版通用接口不记录这类回执。

## 发现草稿与隔离试运行

`workflow drafts` 依次列出有读写权限的应用、页面和元件实例。用返回的 `revision` 固定草稿，查看 `emits`、`listens`、端口 Schema 和已启用的事件绑定。`bound=false` 表示尚无启用的流程绑定。每次翻页传入 `--cursor` 和同一版本。MCP 对应 `workflow_drafts` 和 `workflow_preview`。

```sh
python kanban workflow drafts
python kanban workflow drafts --app APP_ID
python kanban workflow drafts --app APP_ID --page PAGE_ID --revision REV
python kanban workflow preview --app APP_ID --page PAGE_ID --revision REV --binding BINDING_ID --data '{"quantity":7}'
```

试运行只在管理员配置的独立测试环境执行。服务端设置 `KANBAN_PREVIEW_URL`、`KANBAN_PREVIEW_HANDLER`（获准的处理器 ID）和专用的 `KANBAN_PREVIEW_TOKEN`。远程连接使用 HTTPS。测试执行器应隔离生产网络、数据与凭据，校验 Bearer 令牌及固定的流程版本，拒绝不匹配的版本并返回 409。未配置或流程未固定版本时返回 501。输入输出上限各 64 KiB。

`POST /api/v2/workflow/previews` 接受 appId、pageId、bindingId、expectedRevision、data。测试执行器仅收到 `{handlerId, revision, data}`，其中 revision 为流程部署摘要。响应为 `{handlerId, revision, outputs}`，例如 outputs 为 `{"calculated":{"value":14}}`。结果经过输出契约检查，仅同步返回给编排者，不进入生产订阅、历史和重放。

## 校验、发布与回滚

`workflow validate` 重新检查元件端口、绑定权限、Schema 和流程部署摘要。流程绑定需固定 `workflowRevision`，应用发布不会部署外部流程。校验需要应用 read 和 edit 权限，发布与回滚还需要 publish 权限。发布后仍须按需启用 Viewer。

```sh
python kanban workflow validate --app APP_ID --revision REV
python kanban workflow publish --app APP_ID --revision REV --digest DIGEST --request release-1
python kanban workflow releases --app APP_ID
python kanban workflow drafts --app APP_ID
python kanban workflow validate --app APP_ID --revision CURRENT_REV --previous 2
python kanban workflow rollback --app APP_ID --revision CURRENT_REV --previous 2 --digest ROLLBACK_DIGEST --request restore-2
```

`REV` 取自 `drafts`，`DIGEST` 取自校验响应的 `validationDigest`。请求超时后使用相同参数和请求号重试可取得原回执。相同请求号提交不同参数会返回 409。草稿、契约或部署有变化时，重新读取草稿、核对改动并校验，使用新的请求号提交。

`releases` 列出经本接口保存的版本，每页 50 条，`--cursor` 从 0 开始。旧发布入口生成的历史版本没有归档。回滚前先恢复对应的外部部署，再按当前草稿版本和目标历史版本重新校验。回滚创建新发布版本，保留可编辑草稿和启用状态。元件库、主题或流程依赖不匹配时拒绝回滚。MCP 工具对应 `workflow_validate`、`workflow_publish`、`workflow_releases` 和 `workflow_rollback`。

### 按应用启用审批

默认沿用现有发布权限。受控模式下，服务端设置 `KANBAN_PUBLISH_APPROVAL_APPS` 为逗号分隔的应用 ID，或用 `*` 覆盖全部应用。启用后发布与回滚均返回 `approval_required` 和 `approvalId`，旧发布入口拒绝写入。共享模式下配置了审批的应用暂停发布，需切换至受控模式并授权。

独立审批人需拥有该应用的 read、edit、manage 权限。通过 `workflow approval` 查看申请人、操作、草稿版本、验证摘要及回滚来源；核对应用内容，再用自己的会话执行以下命令。

```sh
python kanban workflow approval --app APP --approval ID
python kanban workflow approve --app APP --approval ID --revision REV --digest DIGEST
```

拒绝时将 `approve` 换为 `reject`。审批决定不自动发布。批准后由原申请人重试同一条发布或回滚命令，服务端重新校验权限、版本和部署。已拒绝的申请不能改判；修改草稿、切换流程版本或重新申请均需校验并使用新请求号。MCP 对应 `workflow_approval`、`workflow_approve`、`workflow_reject`。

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
