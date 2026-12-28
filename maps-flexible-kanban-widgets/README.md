# maps-flexible-kanban-widgets

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## 在同一看板使用不同框架

Viewer 按每个元件的 `runtime` 加载运行时。现有 Vue 2 元件复用宿主提供的 Vue，Vue 3 和 React 按需加载。同一个页面可以同时放置三种元件。

从本目录执行下列命令创建独立元件，二选一即可。

```sh
npm run create -- Reading --runtime=vue3
npm run create -- Gauge --runtime=react
```

首次构建前执行 `npm run pack:install`，然后执行 `npm run build -- --include=Reading`，将名称替换为实际工程名。未指定运行时时，脚手架沿用 Vue 2。构建会生成元件包并同步相应的运行时文件，部署前请核对变更。

### 属性、事件和卸载

打包器把元件封装为 Custom Element。Viewer 在挂载前写入 `widgetProps` 和 `widgetListeners`。属性或监听改变时，Viewer 调用元件的 `refreshWidget()`，保留原实例。老版 Vue 2 包继续使用原刷新方式。已发布的 Vue 3 和 React 包需要重新打包才能使用新增的刷新接口。

| 框架 | 向宿主监听器提交 commit 事件 | 清理订阅和定时器 |
| --- | --- | --- |
| Vue 2 | `this.$emit("commit", value)` | `beforeDestroy` |
| Vue 3 | `emit("commit", value)` | `onBeforeUnmount` 或 `beforeUnmount` |
| React | `props.onCommit?.(value)` | `useEffect` 返回清理函数 |

宿主监听器用于组件回调。触发已绑定的业务流程仍使用 `window.widgetHost.emit`。表格中的回调只在宿主提供相应监听器时生效。Vue 3 和 React 将监听器名称首字母大写并加上 `on`，例如 `commit` 对应 `onCommit`。

### 验证

安装 Viewer、元件打包工具、Playwright 和 Chromium 后，在仓库根目录运行 `python scripts/test_widget_runtimes.py`。测试在临时目录创建并打包三个样例，使用 Viewer 加载器在同一页面检查更新、移除与恢复监听、卸载和重新挂载。
