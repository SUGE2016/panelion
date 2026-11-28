# 剩余问题

## 依赖

**chrono 停止维护通知仍保留在 Desktop Cargo.lock。** 它来自 serde_with 的可选支持，`cargo tree --locked --target all --all-features` 未启用 chrono，CI 阻止它进入实际构建。Cargo [#10801](https://github.com/rust-lang/cargo/issues/10801) 会将未启用的弱依赖写入锁文件；修复 [PR #16424](https://github.com/rust-lang/cargo/pull/16424) 尚未合并。升级 serde_with 3.25.0、resolver 3、关闭默认 features 均无法清除记录；手工删除无法通过 `--locked`。未隐藏这条通知，未引入第三方源码副本。

Desktop 依赖官方已合并的 Tauri 提交，而非已发布的完整新版本；7 个相关 crates 统一固定完整 SHA，来源见 [UPSTREAM-DEPENDENCIES.json](UPSTREAM-DEPENDENCIES.json)。正式发布版本可用后需重新验证再切换。

npm 全量依赖图仍有中低风险告警，主要集中在 Viewer、Manager 和元件打包工具。依赖扫描会随公告变化，执行 `python scripts/audit_dependencies.py --fail-on-high` 获取完整结果。

## 功能与部署

- 当前登录用户共享业务资源，admin 额外拥有注册权限；尚无细粒度业务角色与资源归属隔离。
- 登录/API 限流及更细的审计能力仍需完善。
- s3box 读取既有大对象仍占用缓冲内存，后续需流式读取；未覆盖完整 S3 协议兼容性。
- Windows/macOS 原生编译、安装包及 Wayland 实机需验证。Linux X11 的原生编译、10 项窗口回归已通过。
- Android 14 模拟器已验证桥接隔离；扫码、打印、厂商备份迁移、权限交互和实际网络重连需目标设备验收。
- 数据库升级使用合成数据验证；部署方需检查自己的存量数据、索引、权限和外部集成。MySQL/PostgreSQL 备份恢复未纳入自动回退测试。

## 代码质量

核心 Web 链路、Linux Desktop 和关键安全边界有自动检查。历史文件的全面风格统一、各终端完整门禁仍需逐步完善；具体覆盖见 [QUALITY.md](QUALITY.md) 和 [VALIDATION.md](VALIDATION.md)。
