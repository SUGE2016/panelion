# maps-flexible-kanban-service

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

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
