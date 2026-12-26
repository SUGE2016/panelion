<div align="center">

# Panelion · 狮屏

### 让每一块屏，都成为业务的窗口。

**事件驱动 · 请求与执行分离 · 可配置业务流程**

[![Core quality gate](https://github.com/SUGE2016/panelion/actions/workflows/ci.yml/badge.svg)](https://github.com/SUGE2016/panelion/actions/workflows/ci.yml)
[![Source available](https://img.shields.io/badge/Source-Available-16a085)](LICENSE.zh-CN.md)
[![Internal use](https://img.shields.io/badge/内部自用-免费-19395e)](LICENSE.zh-CN.md)

[核心机制](#事件驱动让界面与业务流程各自演进) · [开始体验](#开始体验) · [模块地图](#按需组合你的系统) · [使用许可](#使用许可)

</div>

![Panelion 通用生产看板：指标卡、产线进度、当班任务与交互按钮](docs/images/production-dashboard.png)

<p align="center"><sub>实际 Viewer 运行截图 · 全部为内置模拟数据</sub></p>

Panelion 将应用、页面和元件组合成业务看板，让同一套内容在浏览器、桌面工位和 Android 终端上展示。元件发出事件，后端按配置执行处理器或业务流程，再把结果推回页面。展示、交互与业务执行由各自的接口衔接，便于接入已有系统。

你可以从一个完整的生产看板开始，逐步替换元件、数据来源与事件绑定，构建车间大屏、管理驾驶舱、设备状态页或交互式工位。

## 事件驱动，让界面与业务流程各自演进

**元件表达操作，流程实现业务。** 按钮点击、输入提交等交互形成事件，由宿主统一提交。后端根据事件绑定选择处理器；页面跳转、元件刷新可在前端处理，业务操作交给服务处理器或外部流程引擎。 页面联动和后台元件的配置见[页面本地输入与无界面元件](docs/LOCAL-INPUTS.md)。

**请求提交与执行结果分开传递。** 提交接口返回本次提交的状态，业务执行完成后通过独立回调发布结果。结果先记录，再通过 SSE 推送给在线页面，由订阅相应事件的元件更新内容。这样，流程可以独立组织步骤，页面也能订阅后续结果。

```mermaid
sequenceDiagram
    participant W as 页面 / 元件
    participant S as Panelion Service
    participant F as 业务处理器 / 流程引擎
    W->>S: 提交事件与输入参数
    S->>F: 按事件绑定发起执行
    S-->>W: 返回提交状态
    F->>F: 执行业务步骤
    F->>S: 回调结果事件
    S->>S: 保存结果记录
    S-->>W: SSE 推送结果，更新订阅元件
```

**业务流程由后端配置。** 可以把一个“查询任务”按钮绑定到业务流程，在流程中完成取数、规则判断和结果组织；后续调整数据源或业务规则时，保持事件和结果契约即可复用页面。仓库提供 **Node-RED 与 BPMN 工作流适配**，也可通过 `ServiceHandler` 扩展服务处理器。

| 可配置内容 | 作用 |
|---|---|
| 元件事件 → 处理器 / 流程 | 决定一次操作由谁执行 |
| 绑定参数与输入映射 | 为流程提供页面输入与上下文 |
| 外部流程步骤与版本 | 在业务后端组织规则、调用与执行顺序 |
| 结果事件与元件订阅 | 决定执行结果如何更新界面 |

流程引擎和图形化流程编辑器由部署方另行部署，Panelion 提供接入适配。默认 `KANBAN_WORKFLOW_TYPE=noop`；可配置为 `nodered` 或 `bpmn`，并设置对应的目录、启动地址和访问令牌。当前通用看板示例用于展示与页面交互；工作流联动需要配置引擎、事件绑定和结果回调。

<details>
<summary>查看配置与代码入口</summary>

- [工作流配置](maps-flexible-kanban-service/src/main/resources/application.yml)：`kanban.workflow`。
- [处理器注册与路由](maps-flexible-kanban-service/src/main/java/com/cloume/maps/flexibleKanban/handler/HandlerRegistry.java)：前端动作、服务处理器和流程执行。
- [Node-RED / BPMN 适配](maps-flexible-kanban-service/src/main/java/com/cloume/maps/flexibleKanban/workflow)：目录发现、启动与参数适配。
- [工作流回调](maps-flexible-kanban-service/src/main/java/com/cloume/maps/flexibleKanban/controller/WorkflowController.java)：`/workflow/callback`、结果记录查询。
- [结果记录与推送](maps-flexible-kanban-service/src/main/java/com/cloume/maps/flexibleKanban/workflow/WorkflowFeed.java)、[Viewer SSE 接收](maps-flexible-kanban-viewer/src/util/kanbanRealtime.js)。

</details>

## 从一张看板，到多个业务终端

**把信息放在一起。** 指标卡、产线进度、任务表和交互按钮共同组成业务页面。仓库提供 11 个通用元件，以及可直接创建、发布和启用的完整示例。

**让内容与终端各司其职。** Viewer 负责展示，Service 管理应用、页面、元件和文件；Desktop 与 Android 提供工位入口。桌面端可记住正在看的应用和页面，重启后继续展示。

**把重复操作交给接口。** CLI 与 MCP 复用产品 API，适合脚本和 Agent 工具调用。示例也通过这条真实业务链路创建，无需另一套演示后端。

**从本地起步，按需扩展。** 默认使用 SQLite；可配置 MySQL 或 PostgreSQL。文件使用 S3 接口，随仓提供轻量的 s3box；统一登录可接入配套 OIDC IdP。

## 开始体验

环境：Linux / WSL、JDK 17、Node 24.22.3、Python 3.12、Rust 1.98.1。首次体验只需 **Service + s3box + Viewer**。

```bash
git clone https://github.com/SUGE2016/panelion.git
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
    Service --> Workflow[业务处理器 / Node-RED / BPMN]
    Workflow -->|结果回调| Service
    Service -.->|SSE 结果事件| Viewer
    Viewer[Viewer · 看板展示] --> Service
    Desktop[Desktop · 桌面工位] --> Viewer
    Android[Android · 移动工位] --> Viewer
    IdP[OIDC IdP · 可选登录] -.-> Service
```

| 模块 | 用途 | 入口 |
|---|---|---|
| Viewer | 登录、应用列表、看板展示、元件加载与嵌入 | [源码](maps-flexible-kanban-viewer) |
| Service | 应用与元件 API、事件路由、流程适配、结果推送与授权验签 | [源码](maps-flexible-kanban-service) |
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
npm install --prefix /tmp/panelion-node-red --no-audit --no-fund node-red@5.0.10
export NODE_RED_SCRIPT=/tmp/panelion-node-red/node_modules/node-red/red.js
python scripts/check.py
```

核心检查包含[服务端 OpenAPI 契约和兼容性检查](docs/API-CONTRACT.md)。

Linux Desktop 另有原生编译与 GTK/WebKit 回归任务。其他平台与实体外设的验证范围、chrono 可选依赖通知及后续事项见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。默认保留共享模式；可启用 [App 级授权](docs/APP-ACCESS.md)，分别授予查看、执行、编辑、发布和管理权限，页面继承所属 App。Page 独立授权后置。

| 想了解什么 | 从这里开始 |
|---|---|
| 运行、构建、数据库和对象存储 | [快速启动](QUICKSTART.md) |
| 示例如何创建与扩展 | [通用生产看板](examples/README.md) |
| 代码规范与测试要求 | [质量规范](QUALITY.md) · [测试矩阵](VALIDATION.md) |
| 升级已有部署与回退 | [升级与回退](UPGRADE.md) |
| 代码有哪些变化 | [提交记录](https://github.com/SUGE2016/panelion/commits/main/) |
| 安全状态与未完成事项 | [GitHub Issues](https://github.com/SUGE2016/panelion/issues) · [依赖与安全](SECURITY-REVIEW.md) |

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

发现问题或希望讨论用法？请在 [Issues](https://github.com/SUGE2016/panelion/issues) 中说明模块、复现步骤和预期行为。提交日志前请移除账号、令牌、客户数据和部署地址。
