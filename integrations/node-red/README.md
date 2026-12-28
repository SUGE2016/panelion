# Panelion Node-RED 节点

三个基础节点连接已发布的 Panelion 页面与 Node-RED 流程：

- **Panelion Event**：接收页面事件，业务输入进入 `msg.payload`。
- **Panelion Reply**：将 `msg.payload` 作为一个 JSON 对象回复本次请求，完成执行。
- **Panelion Connection**：配置 Panelion 服务地址、执行账号令牌和入口密钥。

同一页签可放多个 Event。新拖入的 Event 自动生成独立的 Handler UUID。为节点命名，选择 Connection 并部署，然后按 UUID 给应用授权和绑定。移动或重命名时保留 ID。复制节点用于新操作时，点击“生成”换用新 ID。重复 UUID 会阻止派发。

Event 的名称用于显示。可在节点说明中写入 JSON 或 `kanban` 代码块，声明 `handlerName`、`namespace`、`inputs`、`outputs`、`inputSchema` 和 `outputSchemas`。例如 `{"handlerName":"double","inputs":["quantity"],"outputs":["calculated"]}`。同页入口可共用 Reply，保留 `msg._panelion`，输出名须在绑定的 `data.outputs` 中声明。

旧 Event 的 Handler ID 留空时继续使用页签 ID。同页可保留一个旧入口并添加多个 UUID 入口。没有 Event 的旧目录页签继续由原有 HTTP 入口派发。只有 UUID 入口的页签不再额外注册页签 ID。迁移前先核对新入口的应用授权、绑定和部署摘要。

## 安装与连接

在 Node-RED 用户目录安装本目录，或通过 `settings.js` 的 `nodesDir` 加载本目录。需要 Node.js 22.9 或更高版本；真实链路验证使用 Node.js 24、Node-RED 5.0.10。

在 Panelion 中创建专用执行账号，默认用户名 `nodered`，取得其登录令牌后填入 Connection。该账号不需要获得页面编辑或发布权限。入口密钥与执行账号令牌分别配置：

- 服务端 `KANBAN_WORKFLOW_START_URL` 指向 Node-RED 的 `/panelion/execute`。
- 服务端 `KANBAN_WORKFLOW_TOKEN` 与 Connection 的入口密钥相同。
- Connection 服务地址包含 Panelion context path，例如 `http://localhost:8010/flexible-kanban`。
- 自定义执行账号通过 `kanban.workflow.routing.engine-user` 配置。

生产环境启用 HTTPS、Node-RED editor/Admin API 鉴权及 `credentialSecret`。令牌过期后需更换。节点凭据由 Node-RED credentials 管理，导出流程不包含凭据；执行回调密钥只保存在运行时注册表，不放入 `msg`。同一 Node-RED 实例由可信编排者共同使用。

`msg._panelion` 携带执行引用，业务节点需保留；引用本身不授予访问权。Reply 节点验证执行属于当前 flow、输出已授权，服务端再校验执行账号、能力凭据及发起者当前权限。

目前每次执行使用一个完成输出。重启或重新部署 Node-RED 后内存中的执行能力失效，不会自动重跑有副作用的流程；Panelion 中已保存的结果仍可查询。企业 SSO 委托和 Creator 编辑器嵌入由 #12 后续推进。

## 测试

`npm test` 使用 Node 内置测试运行器，无额外依赖。

先构建服务和 Viewer，再设置 `NODE_RED_SCRIPT` 为已安装的 Node-RED `red.js` 路径，运行：

```sh
python scripts/test_node_red_plugin.py
```

可通过 `NODE_BIN` 指定 Node 可执行文件。测试在临时目录启动真实 Node-RED、服务、数据库和对象存储，验证普通用户的两个浏览器实例分别得到 14、6、18，结果不串台。临时凭据随测试目录删除。

授权及请求协议见 [App 级授权说明](../../docs/APP-ACCESS.md)。插件遵循仓库的 ECNU 自定义源码许可；Node-RED 引擎独立安装，遵循其自身许可证。

## 编排者资源选择

双击 Event 节点，选择已保存并部署的 Connection，以编排者自己的 Panelion 账号登录，依次选择 App、Page、元件事件。面板显示输入字段和每个输出的接收元件；个人授权要求同时拥有 `read`、`edit`，企业组可单独授权已发布目标查询。其他入口的绑定不可选。Reply 节点同步显示该绑定的 App、Page、接收元件和输出事件，未声明的输出会显示提示。

选择后保存、部署，入口校验请求的 App、Page、绑定 ID 和发布版本。App 重新发布后需要重新选择并部署，旧选择会拒绝新版本请求。已有未限定来源的节点继续按当前入口的服务端绑定接收请求；勾选“限定来源”可固定到一个已发布绑定。

编辑器登录时指定 `purpose=workflow.targets`，服务端直接签发最长十分钟的查询令牌，仅允许 `GET /api/v2/workflow/targets`。节点拒绝旧服务返回的通用访问令牌，升级时先更新服务。令牌仅保存在编辑器页面内存中，关闭或刷新后清除。密码提交后立即清空。资源代理不使用 Connection 执行凭据。

已登录的宿主可用当前 Panelion 会话调用 `POST /api/v2/workflow/delegations`，仅将响应中的 `token` 作为 `X-Panelion-Editor-Token` 提交给 Node-RED 的 `GET panelion/editor/targets` 代理。委托不超过原会话有效期，原会话退出后失效。普通 App 授权每次查询时生效。独立编辑器登录表单使用本地账号，未传递宿主的通用访问令牌。

受控模式可配置 `KANBAN_EDITOR_GROUPS`，示例为 `{"designers":["APP_ID"]}`。仅在登录时使用已配置 OIDC 提供方 UserInfo 的 `groups` 字符串数组。映射额外开放对应应用的已发布目标查询，不授予草稿编辑、执行、审批、发布或管理权限。应用内处理器授权仍生效。组映射委托最晚于单点登录十分钟后到期，须重新登录刷新组成员关系。未提供 groups 时沿用个人授权。

代理位于 Node-RED Admin API 下，要求 `flows.write` 权限；服务端仅访问已部署 Connection 中的地址，禁止跟随重定向，限制响应大小并设置请求超时。生产环境需同时保护 Node-RED 与 Panelion 的 HTTPS 和登录入口，配置方法见 [Node-RED 官方安全说明](https://nodered.org/docs/user-guide/runtime/securing-node-red)。

资源选择依据已发布的事件绑定，不写入 Creator 草稿、不自动发布 App。当前展示输入字段和输出目标；支持的 Schema 字段和部署摘要校验见下方；未绑定事件发现、企业 SSO 和编辑器内 Schema 编辑仍待补充。

## 输入输出 Schema 与部署固定

在 `/app/event` 的 `data` 中增加可选字段，再发布 App：

```json
{
  "inputs": {"quantity": "source-widget-id"},
  "outputs": {"calculated": "target-widget-id"},
  "inputSchema": {
    "type": "object",
    "properties": {"quantity": {"type": "integer", "minimum": 1}},
    "required": ["quantity"],
    "additionalProperties": false
  },
  "outputSchemas": {
    "calculated": {
      "type": "object",
      "properties": {"value": {"type": "integer"}},
      "required": ["value"],
      "additionalProperties": false
    }
  }
}
```

首期是明确的 JSON Schema 子集：`type`（object/array/string/number/integer/boolean/null）、`properties`、`required`、布尔 `additionalProperties`、`items`、`enum`、`minimum`/`maximum`、`minLength`/`maxLength`、`minItems`/`maxItems`，以及 `title`/`description`。根必须为 object，子节点显式声明单一 type；字符串长度按 Unicode 码点计算。定义限 16 KiB、12 层嵌套；不支持的关键字（含 `$ref`、正则及组合关键字）直接拒绝，不访问外部 Schema。`outputSchemas` 一旦提供必须覆盖所有已声明输出。

发布前校验定义，失败保留旧发布快照。运行时使用已发布 Schema：不合格输入返回 422 且不启动流程；不合格输出返回 422 且不入库、不推送。授权 `/api/v2/workflow/targets` 返回 inputSchema、outputSchemas、workflowRevision，供编辑器或 Agent 使用。旧绑定省略 Schema 时继续接受 JSON 对象。

并发编辑时，按 [Node-RED Admin API v2](https://nodered.org/docs/api/admin/methods/post/flows) 在读取和提交 `/flows` 时发送 `Node-RED-API-Version: v2`，提交携带读取时的 `rev`。遇到 409 时，保留本地修改，重新读入最新配置，核对差异后再提交。`rev` 保护编辑时的配置，`workflowRevision` 保护已发布 App 调用的执行逻辑。

部署固定步骤：

1. 部署并验证 Node-RED 流程。
2. 使用 Connection 的入口密钥读取 `GET /panelion/execute/manifest?handler=<target>`，`target` 填 Event UUID 或旧页签 ID，请求头为 `Authorization: Bearer <入口密钥>`；只返回 handler、revision 和 scope，不返回流程或凭据。该接口供受信任的部署工具调用。
3. 将返回的 `sha256:...` 写入绑定 `data.workflowRevision`，再发布 App。Event 若限定来源，重新选择新的 App 发布版本并部署；所选 App 快照不参与摘要。
4. 服务端预检摘要，Node-RED 执行前再次比对。不同则返回 409，必须验证变更、重新固定摘要并发布。不会自动接受新流程或重跑旧请求。

摘要范围为同一运行时的全部节点配置，包含 Function、连线、配置节点、子流程和环境变量配置，排除布局、说明、凭据值及 Event 所选 App 快照。此保守范围也会因其他流程变更而失配。凭据轮换、外部文件/环境变量的实际值、节点依赖代码更新不在配置摘要内，应由部署管理单独控制。它不提供历史流程并存；Node-RED `rev` 仍用于部署并发控制。

旧绑定未设置 workflowRevision 时保留原执行行为；设置后摘要接口不可用返回 503，不放行执行。查询禁止重定向、连接超时 5 秒、读取超时 10 秒、响应上限 4 KiB。新字段不需要数据库迁移，也不引入运行依赖或第三方源码副本。

## 启动查证与回调重试

服务端使用原连接的入口令牌调用 `GET /panelion/execute/status?handler=...&executionId=...`。运行时返回匹配的操作、请求号、执行号和受理确认。记录仅保留到执行截止时间，重启或重新部署后可能无法查证。缺少记录时保留未知状态，禁止据此重新启动业务。

Reply 节点遇到网络中断、429 或服务端错误时，使用相同结果 ID、序号与内容最多重试两次，受原始截止时间限制。权限错误、冲突和无效结果立即结束。流程已进入 Node-RED 后可在 Panelion 显式停止该执行的回执，通用流程中的外部动作仍可能继续。

## Creator 嵌入与登录

服务端配置 `KANBAN_WORKFLOW_EDITOR_URL=https://flows.example/red/`。Creator 通过 `/api/access/apps/{appId}/editor` 获取地址：必须已登录、App 存在且同时具有 read/edit。默认 shared 模式仍保留共享权限。地址仅允许 HTTPS（本机开发允许 loopback HTTP），不接受用户名密码、query 或 fragment。

Node-RED 使用独立来源，启用官方 `adminAuth`；部署权限由 Node-RED 的 `flows.write` 管理。在 `settings.js` 中配置精确 Creator 来源，并使用随插件提供的中间件：

```js
const creatorOrigins = ['https://creator.example'];
module.exports = {
  // 保留现有 adminAuth 配置和其他运行参数。
  panelionCreatorOrigins: creatorOrigins,
  httpAdminMiddleware: require('node-red-contrib-panelion/embed-settings')(creatorOrigins)
};
```

已有中间件时把该函数加入 `httpAdminMiddleware` 数组；它保留已有 CSP 并追加 frame-ancestors，不移除其他策略。反向代理需同步允许该精确来源，Creator 的 CSP frame-src 需允许编辑器来源。未配置来源、未启用 adminAuth、只读账号都无法完成可编辑嵌入握手。

Creator 事件配置页提供“编排流程”、重新连接及新窗口回退。iframe 只允许 scripts/same-origin/forms，必须与 Creator 跨来源；新窗口使用 noopener/noreferrer。Node-RED 在自身页面登录，Creator 令牌不会进入 iframe URL、消息或 Node-RED。两边登录独立；关闭嵌入不注销 Node-RED 的其他窗口。

postMessage 只接受 hello/ready/context/unauthorized，双方核对精确 origin、source、协议版本、字段集合和随机 nonce；iframe 重载更新 nonce。上下文只显示 App/Page，不调用执行、部署、授权或发布接口。资源发现仍使用编排者个人账号权限。

Creator 每 10 秒复查自身会话及 App 权限，Node-RED 每 5 秒复查编辑权限；请求失败、登出或撤权后关闭嵌入。浏览器限制、网络或 CSP 阻止嵌入时可走新窗口，仍需 Node-RED 自身登录。企业 SSO、用途受限委托后续接入。

同一 Node-RED 运行时的编辑/部署权限覆盖运行时，App 入口授权不划分其中的流程；只向可信编排者开放，跨信任域使用独立运行时。官方配置见 [Node-RED 安全说明](https://nodered.org/docs/user-guide/runtime/securing-node-red)。
