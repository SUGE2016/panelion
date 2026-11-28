<div align="center">

# Panelion · 狮屏

### 让每一块屏，都成为业务的窗口。

**可组合的柔性看板 · 浏览器与工位端 · API / CLI / MCP**

[![Core quality gate](https://github.com/HQIT/panelion/actions/workflows/ci.yml/badge.svg)](https://github.com/HQIT/panelion/actions/workflows/ci.yml)
[![Source available](https://img.shields.io/badge/Source-Available-16a085)](LICENSE.zh-CN.md)
[![Internal use](https://img.shields.io/badge/内部自用-免费-19395e)](LICENSE.zh-CN.md)

[开始体验](#开始体验) · [看看它能做什么](#从一张看板到多个业务终端) · [模块地图](#按需组合你的系统) · [使用许可](#使用许可)

</div>

![Panelion 通用生产看板：指标卡、产线进度、当班任务与交互按钮](docs/images/production-dashboard.png)

<p align="center"><sub>实际 Viewer 运行截图 · 全部为内置模拟数据</sub></p>

Panelion 将应用、页面和元件组合成业务看板，让同一套内容在浏览器、桌面工位和 Android 终端上展示。它提供从元件管理、应用发布到终端展示的源码，也提供 API、CLI 和 MCP 接口，方便接入已有系统与自动化工具。

你可以从一个完整的生产看板开始，逐步替换元件和数据来源，构建适合自己的车间、运营或工位界面。

## 从一张看板，到多个业务终端

**把信息放在一起。** 指标卡、产线进度、任务表和交互按钮共同组成业务页面。仓库提供 11 个通用元件，以及可直接创建、发布和启用的完整示例。

**让内容与终端各司其职。** Viewer 负责展示，Service 管理应用、页面、元件和文件；Desktop 与 Android 提供工位入口。桌面端可记住正在看的应用和页面，重启后继续展示。

**把重复操作交给接口。** CLI 与 MCP 复用产品 API，适合脚本和 Agent 工具调用。示例也通过这条真实业务链路创建，无需另一套演示后端。

**从本地起步，按需扩展。** 默认使用 SQLite；可配置 MySQL 或 PostgreSQL。文件使用 S3 接口，随仓提供轻量的 s3box；统一登录可接入配套 OIDC IdP。

## 开始体验

环境：Linux / WSL、JDK 17、Node 24.22.3、Python 3.12、Rust 1.98.1。首次体验只需 **Service + s3box + Viewer**。

```bash
git clone https://github.com/HQIT/panelion.git
cd panelion
```

按 [快速启动](QUICKSTART.md#运行完整示例) 构建并启动这三个模块，然后在仓库根目录执行：

```bash
python3 examples/create_demo.py
```

输入本地管理员密码，登录 Viewer，在应用列表打开 **“通用生产看板”**。

你将看到计划产量、已完成数量、达成率、合格率、三条产线进度与当班任务。点击 **“模拟下一批”**，指标和进度会随之变化；刷新恢复初始数据。再次执行脚本会复用已发布的示例应用。

→ [完整启动命令](QUICKSTART.md)　→ [示例代码与元件契约](examples/README.md)

## 按需组合你的系统

```mermaid
flowchart LR
    CLI[CLI / MCP] --> Service[Service · 应用与页面 API]
    Manager[Manager · 元件库] --> Service
    Service --> DB[(SQLite / MySQL / PostgreSQL)]
    Service --> Storage[S3 / s3box]
    Viewer[Viewer · 看板展示] --> Service
    Desktop[Desktop · 桌面工位] --> Viewer
    Android[Android · 移动工位] --> Viewer
    IdP[OIDC IdP · 可选登录] -.-> Service
```

| 模块 | 用途 | 入口 |
|---|---|---|
| Viewer | 登录、应用列表、看板展示、元件加载与嵌入 | [源码](maps-flexible-kanban-viewer) |
| Service | 应用、页面、元件、文件 API 与授权验签 | [源码](maps-flexible-kanban-service) |
| Widgets | 11 个通用元件与打包工具 | [源码](maps-flexible-kanban-widgets) |
| Manager | 元件库与元件组管理 | [源码](maps-flexible-kanban-manager) |
| CLI / MCP | 命令行自动化与 Agent 工具接口 | [源码](hqit-kanban-cli) |
| Desktop | Tauri 工位客户端、配置与页面恢复 | [源码](maps-flexible-kanban-desktop) |
| Android | Android 工位客户端与受来源限制的原生桥接 | [源码](maps-flexible-kanban-android) |
| OIDC IdP | 可选的统一身份登录服务 | [源码](hqit-IdP-OIDC) |
| s3box | 轻量 S3 兼容对象存储 | [源码](s3box) |

本仓库提供展示、管理、API 与终端能力；可视化 Creator、AI 业务模块、相机控制和客户专属元件不在公开范围内。页面可通过 API、CLI 或示例脚本创建。

## 认真对待运行与维护

业务 API 默认要求登录令牌；文件路径、ZIP 解压和对象上传设有边界检查。Android 桥接按来源与主框架隔离，Desktop 本地页面启用 CSP。测试覆盖真实登录、看板交互、配置持久化和失败路径。

核心检查与 GitHub Actions 使用同一入口：

```bash
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements-dev.txt
python -m playwright install --with-deps chromium
python scripts/check.py
```

Linux Desktop 另有原生编译与 GTK/WebKit 回归任务。其他平台与实体外设的验证范围、chrono 可选依赖通知及后续事项见 [剩余问题](KNOWN-ISSUES.md)。当前登录用户共享业务资源，部署时应按组织隔离实例。

| 想了解什么 | 从这里开始 |
|---|---|
| 运行、构建、数据库和对象存储 | [快速启动](QUICKSTART.md) |
| 示例如何创建与扩展 | [通用生产看板](examples/README.md) |
| 代码规范与测试要求 | [质量规范](QUALITY.md) · [测试矩阵](VALIDATION.md) |
| 升级已有部署与回退 | [升级与回退](UPGRADE.md) |
| 首次发布包含哪些改进 | [变更摘要](CHANGELOG.md) |
| 安全状态与未完成事项 | [剩余问题](KNOWN-ISSUES.md) · [依赖与安全](SECURITY-REVIEW.md) |

## 使用许可

Panelion 自有模块采用 **ECNU 源码使用许可协议**。

| 使用方式 | 授权要求 |
|---|---|
| 个人自用、企业内部研发、生产、经营与管理 | 免费；允许内部修改 |
| 为他人代开发、代交付 | 需购买商业授权 |
| 二次分发、公开镜像或公开 Fork | 需购买商业授权 |
| 对外托管、SaaS 或其他商业服务 | 需购买商业授权 |

授权方为 **华东师范大学（ECNU）**。完整条款见 [LICENSE.zh-CN.md](LICENSE.zh-CN.md)。s3box 保留 Apache-2.0；其他第三方材料按各自原有许可使用，详见 [第三方声明](THIRD-PARTY-NOTICES.md)。

---

发现问题或希望讨论用法？请在 [Issues](https://github.com/HQIT/panelion/issues) 中说明模块、复现步骤和预期行为。提交日志前请移除账号、令牌、客户数据和部署地址。
