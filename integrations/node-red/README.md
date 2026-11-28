# Panelion Node-RED 节点

三个基础节点连接已发布的 Panelion 页面与 Node-RED 流程：

- **Panelion Event**：接收页面事件，业务输入进入 `msg.payload`。
- **Panelion Reply**：将 `msg.payload` 作为一个 JSON 对象回复本次请求，完成执行。
- **Panelion Connection**：配置 Panelion 服务地址、执行账号令牌和入口密钥。

每个 flow tab 放一个 Event 节点。Panelion 事件绑定的 `handler` 填该 tab 的 ID；Reply 的输出名必须出现在绑定的 `data.outputs` 中。接收 App、Page、元件及运行实例由 Panelion 服务端解析。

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

双击 Event 节点，选择已保存并部署的 Connection，以编排者自己的 Panelion 账号登录，依次选择 App、Page、元件事件。面板显示输入字段和每个输出的接收元件；仅列出当前用户同时拥有 `read`、`edit` 的已发布资源。其他 flow 的绑定不可选。Reply 节点同步显示该绑定的 App、Page、接收元件和输出事件，未声明的输出会显示提示。

选择后保存、部署，入口校验请求的 App、Page、绑定 ID 和发布版本。App 重新发布后需要重新选择并部署，旧选择会拒绝新版本请求。已有未限定来源的节点继续按当前 flow 的服务端绑定接收请求；勾选“限定来源”可固定到一个已发布绑定。

编排登录与执行 Connection 凭据分开：个人访问令牌只在当前编辑器页面内存保留十分钟，关闭/刷新页面后清除，密码提交后立即清空。清除登录不会修改已部署流程。资源代理只接受本次请求的个人令牌，不使用 Connection 的执行账号令牌。当前实现使用现有本地账号登录；OAuth/OIDC 单点登录、限制用途的委托令牌另行接入。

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

部署固定步骤：

1. 部署并验证 Node-RED 流程。
2. 使用 Connection 的入口密钥读取 `GET /panelion/execute/manifest?handler=<flow-tab-id>`，请求头为 `Authorization: Bearer <入口密钥>`；只返回 handler、revision 和 scope，不返回流程或凭据。该接口供受信任的部署工具调用。
3. 将返回的 `sha256:...` 写入绑定 `data.workflowRevision`，再发布 App。Event 若限定来源，重新选择新的 App 发布版本并部署；所选 App 快照不参与摘要。
4. 服务端预检摘要，Node-RED 执行前再次比对。不同则返回 409，必须验证变更、重新固定摘要并发布。不会自动接受新流程或重跑旧请求。

摘要范围为同一运行时的全部节点配置，包含 Function、连线、配置节点、子流程和环境变量配置，排除布局、说明、凭据值及 Event 所选 App 快照。此保守范围也会因其他流程变更而失配。凭据轮换、外部文件/环境变量的实际值、节点依赖代码更新不在配置摘要内，应由部署管理单独控制。它不提供历史流程并存；Node-RED `rev` 仍用于部署并发控制。

旧绑定未设置 workflowRevision 时保留原执行行为；设置后摘要接口不可用返回 503，不放行执行。查询禁止重定向、连接超时 5 秒、读取超时 10 秒、响应上限 4 KiB。新字段不需要数据库迁移，也不引入运行依赖或第三方源码副本。
