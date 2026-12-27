# 测试与验收

测试覆盖如下；Linux Desktop 另通过 10 项原生窗口回归，命令见 UPSTREAM-GTK-VALIDATION.md。

核心质量门禁及 Viewer、Manager 浏览器流程通过。实际运行及构建依赖高危、严重告警为 0；严格依赖门禁通过，结果见 `SECURITY-REVIEW.md`。

| 范围 | 通过数 | 覆盖 |
|---|---:|---|
| Service | 46 | 鉴权、文件、JSON、ZIP 解压限额、JWT 兼容 |
| Manager / Viewer | 41 / 11 | 类型、请求、列表并发与元件契约 |
| CLI/MCP / OIDC | 14 / 7 | 命令行、令牌隔离、PKCE、nonce、会话 |
| 后端 HTTP | 11 | 鉴权、筛选、发布、应用包往返、413 拒绝 |
| s3box Rust / HTTP | 13 / 4 | 路径、原子写入、大小、并发、连接限额与超时 |
| Desktop 配置 / 元件状态 / Vue 3 运行时 | 3 / 4 / 1 | 配置路径、输入状态与真实浏览器挂载 |
| 开发服务器 / 审计范围 | 8 / 10 | Host、跨源、私有文件、真实构建依赖与严格模式 |
| Android JVM | 14 | 桥接参数、来源、TLS、AMQP 帧 |
| Android 仪器测试 | 2 | Android 14 模拟器中执行；跨源 iframe 无桥接、子框架消息拒绝；无跳过 |
| 数据库升级 | 3 | MySQL 8.0、PostgreSQL 16、SQLite；含发布应用与元件，SQLite 备份回退 |

## 命令

核心门禁：`python scripts/check.py`。Java 格式规则作用于 `scripts/java-format-files.txt` 列出的文件，使用固定版本与 SHA-256 的 google-java-format AOSP 四空格格式。

可选 AMQP 端到端测试使用 `python scripts/test_broker.py`。先构建 Service 和 s3box，提供 Docker。默认使用 `rabbitmq:4-management`，可通过 `KANBAN_TEST_BROKER_IMAGE` 指定兼容的管理版镜像。测试在本机临时端口启动独立实例，验证交换机消息通过已登录的 SSE 连接到达，结束时删除实例。

数据库升级：`python scripts/test_database_upgrade.py`，需设置 `KANBAN_BASELINE_JAR` 并提供 Docker，详见 `UPGRADE.md`。

Android：在 Android 模块执行 `sh gradlew testDebugUnitTest assembleDebug connectedDebugAndroidTest`。使用 `ANDROID_SERIAL` 选择测试设备；Android 14 模拟器桥接测试已通过；实体外设验证见 https://github.com/SUGE2016/panelion/issues。


依赖审计：`python scripts/audit_dependencies.py --fail-on-high`。严格门禁通过，报告涵盖完整 npm 图、Service/Android 运行依赖及 Maven/Gradle 构建依赖。原 23 条插件元数据告警的对应关系见 `MAVEN-PLUGIN-AUDIT.md`。

## 验收范围

Android 14 模拟器已验证桥接隔离。实体设备的扫码、打印、权限交互与实际网络中的消息重连仍待验收。Desktop 官方依赖升级的原生编译与窗口测试结果单列于 UPSTREAM-GTK-VALIDATION.md；源码包不附带 GTK/WebKit 系统依赖。
