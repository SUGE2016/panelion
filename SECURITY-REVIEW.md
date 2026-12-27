# 安全与依赖

业务 API 默认要求 Bearer 令牌；注册仅 admin 可调用。当前业务资源为登录用户共享，部署隔离与后续事项见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。

## Service 限流与审计

Service 复用 [Tomcat 固定窗口限流](https://tomcat.apache.org/tomcat-11.0-doc/config/filter.html#Rate_Limit_Filter)。每个服务进程按客户端 IP 独立计数。`KANBAN_LIMITS_SECONDS` 默认为 60，允许 1 至 86400 秒。每类额度须为正整数。

| 配置 | 默认每窗口请求数 | 适用操作 |
|---|---:|---|
| `KANBAN_LIMITS_LOGIN` | 30 | 本地登录、SSO 授权发起和回调 |
| `KANBAN_LIMITS_WRITE` | 300 | 注册、改权及其他写入 |
| `KANBAN_LIMITS_COSTLY` | 600 | 发布、应用包、元件导入与事件、文件上传下载、处理器目录、工作流和实时订阅 |

超限返回 HTTP 429，`Retry-After` 给出一个完整窗口的保守等待秒数。登出和释放订阅保留审计，随时可用。共享出口的工位共用额度，应按实际并发调整。多副本部署若需全局额度，在网关统一限制。

直连时设 `SERVER_FORWARD_HEADERS_STRATEGY=none`。使用[可信反向代理](https://docs.spring.io/spring-boot/how-to/webserver.html)时设为 `native`，用 `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` 精确匹配直接代理地址，如 `^10[.]0[.]0[.]5$`。入口代理须覆盖客户端传入的转发头，附加真实来源地址，并限制服务端口仅代理可访问。

审计日志写入 `logs/audit/`，记录 UTC 时间、服务端请求编号、类别、已匹配的方法、来源 IP、已确认的用户 ID、HTTP 状态和业务码。响应头 `X-Request-Id` 可用于查证。登录失败可能返回 HTTP 200，须同时看业务码。审计字段按[OWASP 日志指南](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html)限定，不采集请求内容、URL、认证头、令牌或回调密钥。异步接口记录受理结果，业务终态由执行回执确认。

部署时预建私有日志目录，仅服务账号可写，授权审计人员只读，禁止通过静态资源或下载接口暴露。按天或 10 MB 分卷，归档保留最多 7 天，归档总量限制 256 MB，轮转和启动时清理。集中采集须沿用相同的访问和保留规则。运行 `python scripts/test_api_limits.py` 可验证直连及代理行为。

## 文件与对象存储

s3box 默认单对象 64 MiB、并发上传 4、连接 64、上传读入 60 秒、连接最长存活 120 秒；按实际接收字节执行限制。应用包最多 2048 个 ZIP 条目，单条目解压 16 MiB、累计 64 MiB；超限拒绝。参数见 [QUICKSTART.md](QUICKSTART.md)。

## 终端

Android WebMessageListener 使用精确 origin，并验证主框架和当前页面；不支持该功能时禁用桥接。Desktop 本地页面使用 CSP，原生测试验证脚本拒绝、配置持久化及窗口路径。Android 备份排除敏感配置。

## 依赖检查

```bash
python scripts/audit_dependencies.py --fail-on-high
python scripts/check_desktop_dependencies.py
```

前者检查完整 npm 图、Service/Android 运行依赖及实际 Maven/Gradle 构建依赖；后者核对 Desktop 官方提交、单一 GTK/glib 链及未启用 chrono 的全平台构建依赖树。GitHub Actions 保留依赖扫描产物。

源码验证中的高危、严重运行与构建依赖告警已处理；npm 中低风险及 chrono 停止维护通知仍保留，详见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。上游公告变化时需重新执行扫描。

许可与依赖许可见 [LICENSE.zh-CN.md](LICENSE.zh-CN.md) 和 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
