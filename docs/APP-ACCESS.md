# App 与页面授权、工作流结果投递

默认 `KANBAN_ACCESS_MODE=shared`，登录用户共享应用资源。需要权限控制时设置 `KANBAN_ACCESS_MODE=controlled`，重启服务后由系统管理员分配 App 权限。

页面默认继承 App 权限。受控模式下，应用管理员可进一步限制用户能看到和能执行的页面。

| 操作 | 能力 |
| --- | --- |
| read | 应用列表、页面与运行结果 |
| execute | 执行已发布事件绑定；正常交互同时需要 read |
| edit | 修改应用、页面、槽位、元件实例和事件绑定 |
| publish | 发布版本及切换启用状态；修改应用设置同时需要 edit |
| pageSend | 在已发布绑定指定的页面内共享回执 |
| broadcast | 向已发布绑定明确列出的同应用页面共享回执 |
| manage | 管理该 App 的授权、删除该 App |

操作互不隐含。常见组合：操作员 `read,execute`；编辑者 `read,execute,edit`；应用负责人增加 `publish,manage`。

首期以本地用户名标识授权主体。编辑器可按 OIDC UserInfo 的 `groups` 授予指定 App 的委托权限。成员变更在重新登录后生效。多租户仍待完成。系统管理员保留全局管理能力；新建/导入应用、共享元件库维护由管理员执行。未登记归属的文件接口与旧全局工作流历史/SSE 对普通受控用户关闭；目录中登记的共享元件脚本可以加载。

目录组使用隔离的 Keycloak 测试实例。设置 `TEST_KEYCLOAK` 为本机 127.0.0.1 的服务根地址，`TEST_KEYCLOAK_PASSWORD` 为该实例 testadmin 的临时口令。运行 `python scripts/test_keycloak_groups.py`，脚本创建临时 realm，验证入组、撤组、重新登录、跨应用拒绝和登出失效，结束时删除 realm。客户目录地址、组名与 App 映射在交付时配置。测试依赖 Service、s3box 和 Playwright Chromium。

## 受控应用的私有附件

仅在受控模式下开放。对象存储桶须关闭匿名读取，访问凭据只配置在服务端。

- 上传使用 `POST /api/v1/apps/{appId}/attachments`，以 `multipart/form-data` 提交非空的 `file` 字段。调用者需要 `read` 和 `edit`。返回的 `result` 包含 `id`、`appId`、`size`（字节）。
- 下载使用 `GET /api/v1/apps/{appId}/attachments/{id}`。服务端逐次检查原应用和当前 `read` 权限，以二进制附件返回内容，禁止缓存。
- 保存应用 ID 和附件 ID 即可。附件不通过共享脚本或旧文件接口分发。导入到另一个应用时需重新上传。备份与恢复应同时覆盖数据库和对象存储。

## 配置授权

`GET /api/access/mode` 返回当前模式。

`PUT /api/access/apps/{appId}/grants/{username}` 完整替换该用户的权限，JSON 请求体示例：

```json
["read", "execute"]
```

传 `[]` 撤销；`GET /api/access/apps/{appId}/grants` 查询授权。请求使用现有 Bearer 登录令牌。共享模式下只有系统管理员可维护授权，防止切换模式后意外启用未经批准的权限。

## 限制页面访问

受控模式下，持有 `manage` 的用户通过 `GET /api/v2/access/apps/{appId}/pages/{pageId}/limits` 查看限制。在该路径后追加 `/{subject}`，用 PUT 替换限制，用 DELETE 恢复继承。

| PUT 请求体 | 作用 |
| --- | --- |
| `[]` | 隐藏页面并撤销该用户在此页的所有订阅。恢复授权后要重新订阅 |
| `["read"]` | 保留查看和接收结果，禁止触发工作流 |
| `["read","execute"]` | 两项能力仍需对应的 App 授权 |

管理员保留全局管理权限。页面限制对页面列表、槽位、目标发现、订阅、执行及结果生效。隐藏页面时，普通用户对该 App 的整体编辑和发布也会停用。附件仍按 App 授权，共用附件中请勿放置仅限个别页面读取的内容。

## 应用处理器授权

Panelion 按应用 ID 和处理器 ID 授权。用户权限决定谁可以编辑、发布或执行，应用授权决定哪些处理器可用。两项检查独立。提供方负责发现和执行，切换实现时沿用相同的逻辑 ID 与输入输出契约。执行端对来源、版本、参数的校验仍然有效。

受控模式下，系统管理员使用 `GET /api/v1/access/apps/{appId}/handler-grants` 查看清单，使用同一路径的 `PUT` 原子替换清单。请求体是处理器 ID 数组，例如 `["navigate", "refresh", "double", "quantity.set"]`。提交空数组撤销全部授权。管理员编辑应用时也受清单限制。共享模式沿用原有共享行为。

**受控模式升级**须先在隔离副本盘点已有绑定并准备每个应用的清单，切换后在开放访问前写入并验证。未配置清单的应用没有可用处理器。应用包不携带部署环境的授权。

- 注册处理器用 UUID `id` 绑定和授权。`qualifiedName` 为 `namespace.name`，同名可跨域共存。UUID 或完整名称重复时拒绝注册。旧绑定和授权可继续使用唯一别名。重名时，管理员按 UUID 重新授权，编辑者按完整名称重新选择后发布。
- 外部目录可在 `kanban` 元数据声明 `{"handlerId":"bd8ededa-312b-48d3-9895-bbf526096220","namespace":"math","handlerName":"double"}`。执行端仍接收自己的目标标识。内置处理器默认域为 `platform`，其他默认为 `default`。未提供 UUID 时按完整名称派生，改名、换域或替换实现前应显式保留原 UUID。
- 元件在目录的 `listens` 声明中填写稳定 ID，例如 `{"name":"run","handlerId":"double"}`。旧声明临时使用元件目录 ID 加点号和端口名，迁移时显式指定逻辑 ID。实例数据不能覆盖目录中的声明。
- Creator 读取 `GET /api/v1/access/apps/{appId}/handlers` 和当前页面的 `inputHandlerIds`，按授权展示候选处理器。读取应用目录需同时具备 read 和 edit。全局 `GET /handlers` 保留给管理员。
- 保存绑定与发布时校验授权。撤权后拒绝新的服务端执行和后续回调。已入库的历史结果仍按原读取权限和订阅归属检查。浏览器本地绑定在下一次读取发布页面时更新。

## 已发布事件绑定

通过现有 `/app/event` 编辑绑定，然后发布并启用 App。示例：

```json
{
  "eventName": "calculate",
  "handler": "bd8ededa-312b-48d3-9895-bbf526096220",
  "enabled": true,
  "target": {"appId": "app-id", "pageId": "page-id", "widgetId": "widget-instance-id"},
  "data": {
    "inputs": {"quantity": "widget-instance-id"},
    "outputs": {"calculated": "widget-instance-id"}
  }
}
```

`widgetId`、输入来源和输出目标均使用放置元件接口返回的实例 `id`，与 Viewer 宿主注册标识一致。`outputs` 为输出事件名到接收实例的映射，接收元件需声明监听该事件。首期仅支持回复发起请求的页面实例，输出为 JSON 对象。

Viewer 读取发布快照：`GET /app/event?appId=...&pageId=...&published=true`。修改草稿不会改变该快照；重新发布后，旧版本订阅停止接收，新请求需要重新建立订阅。已有应用升级后需重新发布，补齐流程配置快照。

### 处理器输入输出契约

目录可在 `kanban` 中声明 `inputSchema` 和 `outputSchemas`，沿用 v2 的 Schema 子集。目录依据 `properties` 与输出名称生成端口。发布时，必填输入必须映射到同页实例，每个输出须映射到同页声明了对应监听事件的实例。草稿中已有的同项 Schema 必须与目录一致。发布快照保存 UUID 和契约，运行中更换实现须保留 UUID、契约和行为语义。变更契约或取消原有版本锁定需重新发布。

旧目录未声明 Schema 时，已有绑定继续使用原有校验规则。旧应用已有匹配的绑定 Schema 时可直接切换。带输出契约的调用统一走 v2，旧事件接口不接收这种调用。Node-RED 适配器负责版本检查和远端调用。进程内 Java 实现可实现 `ServiceHandler.Scoped`，只接收输入、已声明的固定参数和结果回传函数。两者共用授权、请求去重和结果校验。仅实现旧接口的提供方继续使用原入口。

### 并行工作流连接

`kanban.workflow.type` 继续控制默认提供方。服务端可通过 `kanban.workflow.connections` 增加独立连接。同一个 App 可以把两个元件分别绑定到不同连接的同名操作。

```yaml
kanban:
  workflow:
    connections:
      - id: north
        type: nodered
        start-url: https://nr-north.example.org/panelion/execute
        engine-user: north-runner
        token: ${NORTH_INGRESS_TOKEN}
        handlers:
          calculate: "1550b8c3-c260-4aad-83ad-d6775e72081d"
```

每个连接使用独立的 Panelion 执行账号和入口令牌。Node-RED 连接节点持有该账号的回调凭据，服务端的 `token` 与节点的入口令牌一致。以环境变量或部署密钥传入，凭据不进入 App。新增连接从本地配置读取操作清单，配置变更后重启服务。默认提供方仍沿用原目录。

`handlers` 的值须与实际 Event 的 UUID 一致。操作显示为 `north.calculate`，受控模式用 UUID 授权。连接 ID、操作目标和 UUID 写入发布快照，迁移连接须重新发布。每个绑定至少配置一个输出，按需固定 `workflowRevision`，通过 v2 请求执行。第二个连接可以复用操作名，连接 ID 和 Event UUID 须唯一。

进程内引擎可直接注册 `WorkflowEngine` Spring Bean，提供本地操作目录和能力声明，在 `prepare` 中校验选中的绑定，通过 `Prepared` 的回传函数交回结果。未声明版本校验能力的引擎拒绝带版本锁的请求。`zeebe` 和未配置启动地址的 `n8n` 保持停用。

### n8n 同步 Webhook

在 `kanban.workflow.connections` 中增加独立连接。下例使用 Spring 配置文件，令牌从部署环境注入。

```yaml
- id: automation
  type: n8n
  start-url: https://automation.example.org/webhook/
  token: ${PANELION_N8N_TOKEN}
  handlers:
    double: 75ae3ee5-0b2d-4c3f-adaa-df51aa37b57e
```

按 UUID 向 App 授予操作权。管理员在 n8n 中配置两个受保护的 POST Webhook，认证方式为 Header Auth，头名为 `Authorization`，值为 `Bearer ` 加令牌。令牌使用 16 至 512 位随机 URL 安全字符。生产连接使用 HTTPS，回环地址也允许 HTTP。两个入口均需返回 HTTP 200 和一个 JSON 对象。

| 相对路径 | 请求 | 回应 |
| --- | --- | --- |
| `<UUID>/manifest` | 空对象 | `handler` 为操作 UUID，`revision` 为 `sha256:<64 位小写十六进制摘要>` |
| `<UUID>/<64 位摘要>` | `requestId`、`executionId`、`input` | 最后节点的首条 JSON 对象，例如 `{"value":14}` |

部署时对流程导出文件计算 SHA-256，再添加版本清单和带摘要的执行路径。清单与业务入口在同一流程中发布。业务逻辑变更时重新生成两个入口，旧执行路径停止接收新请求。清单由部署方维护，直接在 n8n 内修改节点并沿用旧摘要，会使版本检查失效。可运行示例见 [n8n 测试流程](../scripts/n8n_fixture.py)。

Agent 在绑定中传入 `workflowRevision`，同时指定一个输出及其目标元件。校验、发布和发起请求时，服务端核对操作和版本，版本不符返回 409，清单不可用返回 503。服务端在执行前固定目标地址，重启恢复时复核。普通未锁版的旧绑定仍可访问 `<UUID>`，Agent 发布要求锁版。

结果由 Panelion 按请求绑定投递，最多 64 KiB，网络读取超时 10 秒。n8n 无需接收回调凭据。工作流应按执行 ID 去重。读取超时后启动状态为 `unknown`，重复请求仅查原回执。当前适配器声明 `START` 和 `REVISION_GUARD`，引擎侧查证和取消尚未接入。调用引擎取消返回 `409 CANCELLATION_UNSUPPORTED`，停止本地投递是独立操作。

## 同页投递和跨页广播

默认 `delivery` 为 `reply`，只回到发起订阅。共享结果须在受控模式下同时满足发布配置、发送权限和接收订阅。原发起者仍走原有 SSE，执行状态、取消和原执行历史仅对原请求开放。

- 在事件绑定的 `data` 中设置 `"delivery":"page"`，发送者须另有 `pageSend` 权限。同页其他订阅收到 `outputs` 指定的结果。
- 设置 `"delivery":"broadcast"`，发送者须另有 `broadcast` 权限，且能读取每个目标页面。以下绑定将 calculated 交给本页的 result-a 和另一页的 result-b。请替换为实际页面 ID 与元件实例 ID。

```json
{
  "delivery": "broadcast",
  "outputs": {"calculated": "result-a"},
  "broadcastTargets": {"monitor-page": {"calculated": "result-b"}}
}
```

最多指定同一个 App 内的 16 个其他页面，每页须映射全部输出，接收元件须声明对应监听事件。共享权限须显式分配，包括管理员。请求方和执行引擎都不能临时追加目标。

Viewer 自动为有监听元件的受控页面申请接收。自定义客户端创建订阅时传 `"receiveShared":true`，服务端返回同名字段表示该页面有共享绑定。只向请求创建时已订阅相同发布版本的接收者投递。新订阅无法补收旧消息。

用 `GET /api/v2/workflow/subscriptions/{id}/deliveries?after=0` 读取共享结果，每批最多 50 项。使用返回的 `after` 继续读取，按订阅内的 `offset` 去重。重连和服务重启沿用原订阅与游标。服务端复核发送者、接收者、会话、发布版本与目标权限。Viewer 约每 1.5 秒查询一次，切换页面或退出时停止。

## v2 请求与结果

1. `POST /api/v2/workflow/subscriptions`，请求体包含 `appId,pageId`；返回服务端签发的订阅 ID。订阅绑定当前登录会话、App/Page 与发布版本，最长一小时，且不超过登录令牌有效期。
2. `POST /api/v2/workflow/requests`，请求体包含 `subscriptionId,bindingId,clientRequestId,data`。返回 HTTP 202、请求/执行 ID 与启动状态。相同订阅中重复同一请求键与输入不会再次启动；同键不同输入返回 409。
3. `GET /api/v2/workflow/executions/{id}/stream?subscriptionId=...&after=0` 接收 SSE；`GET .../{id}/results?subscriptionId=...&after=0` 读取历史。`after` 为本次执行的结果序号。两个接口执行相同授权检查。
4. 执行端通过 `POST .../{id}/results` 回调，同时提供专用执行账号 Bearer 令牌与 `X-Panelion-Execution-Key`。请求体只接受结果，不允许指定目标 App/Page。
5. `DELETE /api/v2/workflow/subscriptions/{id}` 关闭订阅。撤权、登出、页面失效后不再允许读取或回复。

同一登录会话可用 `GET /api/v2/workflow/executions/{id}?subscription-id=...` 查询原订阅的执行进度。返回 `executionId`、派发状态 `dispatch`、结果状态 `outcome`、最新结果序号 `sequence` 和截止时间 `deadline`。权限与结果重放一致。

- 派发状态包括 `queued`、`dispatching`、`accepted`、`rejected`、`unknown`、`not_sent`。Node-RED 入口须返回 HTTP 202 和 `{"accepted":true}`，兼容空的 202。回执丢失或无法确认时保留 `unknown`，相同请求键不会触发二次执行。
- 结果状态包括 `PENDING`、`PROGRESS`、`COMPLETED`、`FAILED`、`EXPIRED`，由 Panelion 已收到的回调与执行截止时间确定。派发未确认时仍可能收到终态。超时表示回传窗口结束，外部工作流可能仍在运行。

### 启动查证与取消

下表路径相对 `/api/v2/workflow`。查询要求原登录会话、有效订阅和当前读取权限。查证与取消还需原 App 的执行权限、处理器授权和有效发布版本。

| 操作 | HTTP 调用 | 语义 |
|---|---|---|
| 首次请求丢失响应 | `GET /requests?subscription-id=...&client-request-id=...` | 按原请求键读取状态，未找到返回 404，不创建执行 |
| 核实引擎是否受理 | `POST /executions/{id}/verifications?subscription-id=...` | 只向原适配器查证，核对操作、请求及执行身份。无法确认时保留原状态 |
| 取消一次执行 | `POST /executions/{id}/cancellations`，正文 `{"subscriptionId":"..."}` | 待派发可直接取消。已派发需引擎确认，未支持时返回 409 和 `CANCELLATION_UNSUPPORTED` |
| 仅停止回执 | 同一取消接口，正文增加 `"deliveryOnly":true` | 对已派发请求关闭该执行的实时投递和后续回调，保留先前的授权历史。外部业务可以继续 |

`startConfirmed` 表示已取得受理确认或收到经过验证的结果。取消状态 `cancellation` 为 `NONE`、`CANCEL_REQUESTED`、`CANCELLED`、`DELIVERY_STOPPED` 或 `UNCONFIRMED`。只有确认未发送或引擎确认中止，结果状态才为 `CANCELLED`。取消期间先到的终态有效，取消未获确认。重复取消不会重复调用引擎。

执行记录与待派发输入在同一事务中保存。待发输入受业务数据库访问规则保护，领取或撤销后从待发表移除。领取时生成一次性回调凭据，数据库只保存其摘要。重启后复核会话、授权、发布版本、输入摘要和引擎目标，仅续发尚未领取的任务。领取后超过 30 秒没有派发结论时显示 `unknown`，保留原执行号并等待查证或回执。外部副作用仍须由引擎按执行号去重。

续传使用服务端实际返回的序号，首次读取传 `0`。若恢复备份后原序号不存在，历史和 SSE 返回 HTTP 409 及 `RESYNC_REQUIRED`。Viewer 通过原订阅和请求号重新查证一次，只应用当前快照的最后一条结果及后续更新。权限失效和取消不会触发重新同步。

Viewer 在原标签页内断线时按已接收序号续读。刷新后，元件完成监听登记时通过原订阅和请求号查证，再恢复回执。恢复记录只包含 App、页面、订阅、请求号、游标和截止时间。新开标签页、切换页面或切换登录会话不会接管原任务。启动响应丢失时只查询，未获确认时请核查执行记录后再决定是否重新操作。

### 回调示例

```json
{"id":"result-id","sequence":1,"kind":"COMPLETED","output":"calculated","json":"{\"value\":14}"}
```

回调能力只发给执行端，数据库保存摘要；不会包含在浏览器受理响应中。结果落库后通过 SSE 读取，重复结果去重、终态不被覆盖。服务端每秒检查在线订阅及新结果，连接最长一分钟，客户端可携带序号续传。

执行启动状态 `unknown` 表示网络故障等原因使启动结果无法确认，禁止盲目重复执行。当前没有自动启动重试队列；执行端仍可凭已收到的执行上下文回调。原 v1 接口在共享模式下保留，受控模式的业务流程使用 v2。

## 验证

后端：`sh mvnw test package`；集成测试：`python scripts/test_app_access.py`、`python scripts/test_scoped_workflow.py`。

Node-RED 与真实 Viewer 的验证见 [插件说明](../integrations/node-red/README.md)。

应用包导出包含引用文件；受控模式暂由管理员执行，待文件归属授权接入后再开放给应用编辑者。


## 编排资源发现

`GET /api/v2/workflow/targets` 使用当前用户登录令牌。无 App 参数时分页返回同时允许 read/edit 的已发布应用；带 `appId` 返回其页面，带 `appId,pageId` 返回已发布的元件事件绑定及输入字段、输出目标。每层可带 `revision` 校验发布版本。

分页参数 `cursor` 为从 0 开始的页号，`limit` 默认 50、最大 100；响应为 `kind,items,nextCursor`，空 nextCursor 表示结束。App 权限过滤先于分页。无权或不存在的直接资源引用统一返回 404，版本变化返回 409；配置的执行账号禁止调用此资源发现接口。

接口返回显示名称与稳定实例 ID，不包含运行结果、执行能力或连接凭据。撤销 edit 后立即失去发现权限，已有业务执行是否允许仍按 execute/read 独立判断。

### 独立联调

- 运行 `python scripts/test_n8n_webhook.py` 使用本机 Docker 启动隔离的 n8n，自动发布翻倍流程，完成验收后销毁容器和凭据。复用已有测试实例时，同时设置 `TEST_N8N_BASE`（127.0.0.1 的 Webhook 前缀）、`TEST_N8N_HANDLER`（UUID）、`TEST_N8N_TOKEN` 和 `TEST_N8N_REVISION`（带 sha256 前缀）。验收使用合成数据，分别覆盖 Agent 编排、版本漂移、结果隔离、重复请求和响应超时。
- 测试复用 ServiceFixture，需预先构建 Service 和 s3box。
