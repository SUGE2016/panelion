# 安全与依赖

业务 API 默认要求 Bearer 令牌；注册仅 admin 可调用。当前业务资源为登录用户共享，部署隔离与后续事项见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。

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
