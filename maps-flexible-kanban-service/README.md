# maps-flexible-kanban-service

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## Creator 授权

默认沿用内部自用模式。设置 `KANBAN_LICENSE_REQUIRED=true` 时，通过 `KANBAN_LICENSE_FILE` 指定签名许可证文件。编辑入口、草稿、页面及元件变更、工作流编排和发布操作逐次校验许可证，管理员也适用。通过许可校验后仍须满足原有应用权限。

显式声明 `features` 的许可证需包含 `creator`。空列表和仅含 `viewer` 的列表不授予编辑能力。未声明该字段的有效旧证保持原行为。`GET /license` 的 `creatorAllowed` 表示许可状态。编辑操作未获许可时返回 HTTP 403。Viewer 展示、实时订阅和已发布工作流的运行规则保持不变。

## 发布快照升级

升级前备份数据库，预留表锁时间。使用默认 `KANBAN_DDL_AUTO=update` 时，MySQL 和 PostgreSQL 首次启动会把 `panel_for_page_client` 中仍为 `varchar(255)` 的 `component_ids` 和 `styles_string` 扩为 `text`。SQLite 无需改表。

由 DBA 管理表结构时，在启动新版服务前检查列类型，仅对仍为 `varchar(255)` 的列执行对应变更。

```sql
-- PostgreSQL
ALTER TABLE panel_for_page_client
  ALTER COLUMN component_ids TYPE text,
  ALTER COLUMN styles_string TYPE text;
```

```sql
-- MySQL
ALTER TABLE panel_for_page_client
  MODIFY COLUMN component_ids text,
  MODIFY COLUMN styles_string text;
```

升级后打开已有应用，核对已发布面板的元件顺序和样式。MySQL 的 `TEXT` 每列最多容纳 65,535 字节。

## 统一登录按钮

启用 SSO 后，设置 `KANBAN_AUTH_SSO_PROVIDER_NAME=HQIT 统一身份服务`，Viewer 和 Manager 登录页会显示「通过 HQIT 统一身份服务登录」。仅填写服务名称，未指定时显示「通过组织账号登录」。该配置只影响文案，认证地址仍来自 OIDC 配置。

## Viewer 自定义菜单

在 Service 环境变量中列出允许嵌入的来源，重启 Service 后生效。

```sh
KANBAN_SHELL_EMBED_ORIGINS=https://reports.example,https://tools.example:8443
```

每项为协议、主机和端口，默认端口可省略。仅允许 HTTPS，本机开发可显式加入 HTTP 回环地址。留空时关闭全部自定义菜单。仅加入可信站点，目标系统自行校验登录和业务权限。白名单校验初始地址，如需限制重定向目标，在 Viewer 反向代理中配置 CSP 的 `frame-src`，同时保留所需的 Creator 和 Manager 来源。

管理员在 Viewer 的「设置 → 自定义菜单」维护名称、地址、参数和显示状态。原浏览器中的菜单可逐条检查后导入，不自动上传。地址和参数会发送给有权查看的用户，请勿填写凭据。

- 共享模式下，已登录用户可以看到已启用的菜单。
- 受控模式下，菜单必须绑定有效的应用 ID。普通用户需要该应用的 `read` 权限。撤权后下次进入菜单或刷新时重新校验，目标系统的既有会话由目标系统管理。
- 白名单移除来源或应用失效后，管理员仍可在设置中修正或删除停用项。旧表 `viewer_shell_embed` 新增可空字段 `app_id VARCHAR(255)`，手工管理表结构时先补齐该列。

`GET /settings/shell-embeds?visibleOnly=true` 返回当前用户可打开的菜单。管理员省略 `visibleOnly` 可查看隐藏项和停用项。管理员使用 `POST` 新增、`PUT /{id}` 修改、`DELETE /{id}` 删除，或以 `PUT` 提交完整数组并按数组顺序替换。Viewer 使用默认范围 `site`。
