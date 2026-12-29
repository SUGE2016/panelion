# 代码质量与测试规范

质量检查按 [ISO/IEC 25010:2023 产品质量模型](https://www.iso.org/standard/78176.html) 中的功能正确性、可靠性、安全性和可维护性组织。认证与访问控制用例参考 [OWASP ASVS](https://asvs.owasp.org/)。具体编码要求由仓库配置及检查命令执行。

## 编码约定

| 范围 | 规则 | 检查 |
|---|---|---|
| 全仓文本 | UTF-8、LF、末尾换行；语言缩进见 `.editorconfig` | 编辑器按配置执行 |
| Java | 沿用 4 空格；类名、方法名、明确导入及异常处理参考 [Google Java Style](https://google.github.io/styleguide/javaguide.html)；新增依赖优先构造器注入 | 编译、JUnit、针对修改的审阅 |
| Manager | 现有 ESLint + TypeScript；改动文件使用现有 Prettier 配置 | 0 lint 错误、0 警告、类型检查、改动文件格式检查 |
| Viewer | 现有 Vue ESLint 规则；元件契约测试与真实浏览器流程 | lint、Mocha、生产构建、Playwright |
| Python | Ruff 基础错误检查及常见缺陷检查；异常保留原因；新增脚本按 Ruff 格式化 | CLI、IdP、scripts、examples 全量 lint；新增脚本格式检查 |
| Rust | Cargo 锁定依赖构建；对象存储行为由跨模块测试覆盖 | s3box release 构建、Cargo test、实际上传读取 |

Java 和 Manager 的固定检查范围见 `scripts/java-format-files.txt` 和 `scripts/manager-format-files.txt`。在 Git 工作区还会检查新增和改动的 Java 文件、Manager 的 src 和 tests 下的 JS、TS、Vue 文件，以及 CLI 和 IdP 下的 Python 文件。Java 使用固定版本的 google-java-format AOSP，Manager 使用 Prettier，Python 使用 Ruff。PR 以目标分支为基准，本地默认与 origin/main 的共同祖先比较，包含未提交和未跟踪的源码。可用 `FORMAT_BASE` 指定基准提交。源码归档仅执行固定范围的检查。

Viewer 的生产构建保留 webpack 的 244 KiB 提示。运行 `python lab/size.py --check dist` 检查入口、JS 和 CSS 总量，以及 ECharts、X6、Vue 2 的原始和 gzip 体积。三项兼容资源须按需加载，新增超过 244 KiB 的 JS 或 CSS 会使检查失败。

修改应解决具体问题并保持范围清晰。功能变更与大批量格式变更分别提交；历史文件随实际修改逐步治理。删除死代码时先确认引用；新增类型避免使用 `any`；业务错误和基础设施错误分别处理。

## 可执行门禁

环境：JDK 17、Node 24.22.3、Python 3.12、Rust 1.98.1，浏览器运行所需系统依赖。

```bash
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements-dev.txt
python -m playwright install --with-deps chromium
python scripts/check.py
```

GitHub Actions 调用同一条 `python scripts/check.py`。本地可用 `NPM_CONFIG_REGISTRY=https://registry.npmmirror.com` 指定镜像；不设置时使用 npm 官方源。

门禁覆盖 Python lint/格式、Service 测试与打包、s3box 构建、CLI 测试、Manager lint/类型/格式/测试/构建、Viewer lint/单元测试/构建、HTTP 鉴权回归及真实 Viewer 和 Manager 浏览器验收。s3box 包含 13 项路径、上传限额、并发上传与监听配置测试；另通过实际上传、读取和看板展示验证。

## 测试要求

- 认证：匿名读写、注册权限、无效/过期/无有效期/撤销令牌、已删除用户、正常访问；数据库故障保留服务端故障语义。
- API：成功与失败返回格式、分页总数、元件组增删改查；禁止仅以 HTTP 200 判断业务成功。
- CLI/MCP：命令流程、HTTP 失败、非 JSON 响应、跨服务令牌保护、重定向限制和无效工具参数。
- 文件：拒绝本地路径穿越与符号链接越界；脚本保留完整换行。
- OIDC：Unicode 密码、失败登录及 HTTPS Secure/HttpOnly 会话 Cookie。
- 元件：无效脚本、非法导出契约、编辑属性隔离；通过真实 Viewer 加载示例元件。
- 示例：上传脚本、创建目录元件、放入页面、发布并启用应用；重复执行不再创建第二个应用。
- 浏览器：真实登录、进入应用、数据展示、按钮更新、刷新恢复和平板视口；Manager 登录、元件列表、下载内容一致性和筛选恢复；不以注入登录状态代替登录流程。

测试使用随机本机端口、临时数据库及对象存储目录，自动停止子进程；不读取现场数据库或使用真实账号。模拟数据须在画面中标明。

## 零警告门禁

Manager 源码和测试要求 ESLint 零错误、零警告；`scripts/check_frontend.py` 使用 `--max-warnings 0`，不保留历史警告豁免。外部输入使用 `unknown` 并在边界校验，API、组件和表格数据使用明确类型。

回归测试覆盖请求鉴权头、Blob 下载、业务错误、分页与筛选重置、并发请求顺序、区域切换、响应转换、防抖节流及取消请求清理。

当前覆盖重点为核心 Web 使用链路。细分业务角色与资源归属、第三方依赖剩余告警治理、限流、Windows/macOS 与实体 Android 运行测试，以及历史文件的全面风格治理仍有待完成。当前登录用户使用共享业务资源；admin 额外拥有注册权限。

## 提交验收

说明改动影响、测试结果及剩余限制。新增功能须提供可运行示例或对应测试；修复缺陷须保留可复现的回归用例。CI、README 和运行脚本中的工具版本与命令应一致。

## 客户端与元件检查

Desktop 配置路径的 3 项 Rust 测试及通用元件的 4 项状态测试已纳入核心检查。元件完整构建在 `maps-flexible-kanban-widgets` 下执行 `npm ci --prefix build/pack --legacy-peer-deps`、`npm test`、`npm run check:boundary`、`npm run build:zip`。

Android 配置 JDK 17、Android SDK 34 后执行 `sh gradlew testDebugUnitTest assembleDebug`，包含 14 项桥接、页面来源、TLS 主机名与 AMQP 帧测试。网页摄像头和麦克风请求默认拒绝；仅向配置地址的同源页面推送设备信息与事件。SSO 可继续跳转，跨源页面不接收设备令牌。实机 WebView、权限弹窗和外设行为需在目标设备验收。

Desktop 前端执行 `npm ci --ignore-scripts && npm run build`；配置路径优先 HOME，缺失时使用 Windows USERPROFILE。Linux 完整原生构建仍需要用户安装 GTK/WebKit 开发库。

s3box 默认仅监听 127.0.0.1；跨主机部署需显式设置 bind 和非默认密钥。对象数据目录应由服务账户独占管理，禁止其他进程同时更换路径或符号链接。上传并发、连接及超时预算见 QUICKSTART.md。单对象默认限制 64 MiB，通过 `--max-object-bytes` 或 `S3BOX_MAX_OBJECT_BYTES` 设置；0 不允许。按实际接收字节计数，超限返回 EntityTooLarge，保留已有对象。上传 HTTP 边界测试已加入统一 CI；全量 S3 协议兼容性仍待补充。

## 安全回归

Android 使用 WebMessageListener 的精确 origin 规则，并校验消息主框架和当前页面来源。跨源 iframe 不获得桥接对象，直接来自子框架的消息不执行原生操作；不支持该 WebView 功能的设备禁用桥接。`sh gradlew assembleDebugAndroidTest` 构建隔离测试 APK；连接测试设备后运行 `sh gradlew connectedDebugAndroidTest`。

`python scripts/test_upload_limits.py` 覆盖实际 HTTP 的限额边界、超限不覆盖原对象及无长度分块请求拒绝。`python scripts/test_vendor_runtime.py` 验证内置 Vue 3 运行时。OIDC 覆盖 PKCE 授权码、nonce、userinfo、重复兑换和错误跳转地址。Fastjson 使用 noneautotype 构建与 SafeMode，并通过拒绝类型选择的测试。

依赖升级、告警范围和未完成项目见 `SECURITY-REVIEW.md`。

后端使用 Spring Boot 4.0.10 / Spring 7.0.11，编译及运行最低 Java 17。API 文档由 springdoc 提供，地址为 `/v3/api-docs` 与 `/swagger-ui/index.html`，继续要求登录鉴权。JWT 回归覆盖已有 HS256 令牌与篡改拒绝；HTTP 回归覆盖应用类型筛选、软删除、应用包导出/导入及 API 文档鉴权。框架适配保留现有应用 API 和数据模型。

## 升级与依赖检查

数据库升级和回退测试见 `UPGRADE.md`；完整测试矩阵见 `VALIDATION.md`。安全工作流执行严格 --fail-on-high 门禁，检查完整 npm 图、运行依赖以及 Maven/Gradle 解析构建依赖。Maven 显式插件和版本覆盖必须有执行及解析证据；规则见 MAVEN-PLUGIN-AUDIT.md。
