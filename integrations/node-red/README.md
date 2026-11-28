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

资源选择依据已发布的事件绑定，不写入 Creator 草稿、不自动发布 App。当前展示输入字段和输出目标；领域 JSON Schema、未绑定事件发现及 Node-RED 内部流程内容摘要校验仍待补充。
