# 通用生产看板

示例包含计划产量、已完成数量、计划达成率、合格率、三条产线进度和当班任务。所有数据均为内置模拟数据；“模拟下一批”按钮更新当前页面中的数量与进度，刷新后恢复初值。

## 启动

按根 README 构建并启动 Service、s3box 和 Viewer。Service 的 `S3_ENDPOINT`、`S3_ACCESS_KEY`、`S3_SECRET_KEY` 应对应 s3box 的地址与凭据。系统会在对象存储中保存示例元件脚本。

在仓库根目录运行：

```bash
python3 examples/create_demo.py
```

按提示输入 admin 密码。默认后端为 `http://127.0.0.1:8010/flexible-kanban`，Viewer 为 `http://127.0.0.1:9081`。可用 `KANBAN_URL` 和 `KANBAN_VIEWER_URL` 覆盖地址；自动化环境可使用 `KANBAN_ADMIN_PASSWORD`，命令输出不包含凭据。

脚本会上传 `dashboard.js`、创建元件与页面、放置元件、发布并启用应用，随后输出应用 ID、页面 ID 和 Viewer 地址。打开 Viewer，登录后在应用列表进入“通用生产看板”。重复运行将复用已发布的示例应用。

`hqit-generic-demo` 是示例专用应用类型。发现未完成的示例时，脚本会报告错误；删除该示例应用后可重试。脚本不清空已有业务数据。

## 元件结构

`dashboard.js` 使用宿主现有 Custom Element 契约，包含 `format`、`runtime`、`tag` 和 `install`。页面与元件通过产品 API 创建；元件代码来自经认证的文件接口。此原生 Web Component 无需额外前端构建，运行在 Viewer 的 Vue 2 宿主内。

`create_demo.py` 复用产品 CLI 的 `KanbanClient` 完成 JSON 请求。页面、元件和发布仍由 Service 管理，没有独立的演示数据接口。

## 验证

完整质量检查见 `QUALITY.md`。已构建后可单独运行：

```bash
python scripts/test_auth.py
python scripts/test_demo_browser.py
```

测试自动启动仅监听本机的 Service 和 s3box，使用临时数据；浏览器测试使用真实 Viewer 生产构建。指定 `KANBAN_SCREENSHOT` 可保存验收截图。
