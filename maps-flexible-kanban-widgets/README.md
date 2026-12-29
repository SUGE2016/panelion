# maps-flexible-kanban-widgets

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## 在同一看板使用不同框架

Viewer 按每个元件的 `runtime` 加载运行时。已发布的元件可以直接加载，无需重新打包。同一个页面可以同时放置三种元件。

从本目录执行下列命令创建独立元件，二选一即可。

```sh
npm run create -- Reading --runtime=vue3
npm run create -- Gauge --runtime=react
```

打包器支持 Vue 3 和 React 源码，脚手架默认使用 Vue 3。以 Reading 为例，省略 `--include` 可构建全部通用元件。

```sh
npm ci --prefix build/pack --legacy-peer-deps
npm run build -- --include=Reading
```

构建会同步 Vue 3 和 React 运行时。已发布的 Vue 2 元件继续由 Viewer 按需加载。如需修改旧版 Vue 2 源码，请使用原打包器，或先迁移组件和生命周期钩子，再更新 `widget.json`。新版打包器发现 `runtime: vue2` 时会在清理输出目录前中止。

卡片、表格、日期选择器和开关按组件引入 Element Plus。日期选择器通过 `widgetHost.refreshPage(id, value)` 通知同页表格刷新，日期值使用毫秒时间戳。全屏开关通过 `widgetHost.setFullscreen(id, enabled)` 请求 Viewer 切换全屏。部署这些新包前，请升级到支持上述接口的 Viewer。

### 日期选择器和表格共用依赖

默认构建生成独立脚本。页面通常只用其中一个控件时，独立脚本的首次下载量更小。两者经常同页使用时，可在元件目录执行以下命令。

```sh
npm run build -- --shared-ui --output dist/shared
```

先将 `dist/shared/runtime/` 的全部文件部署到支持共享控件的 Viewer 的 `widget-runtime/` 目录，保留原有 `vue2.js`。确认运行时生效后再导入新版元件。更新时保留旧哈希文件，供已打开的页面使用。共享构建仅写入输出目录。

`B_DateTimePicker` 和 `B_Table` 分别声明 `el-date-picker` 和 `el-table`，首次使用时下载对应控件和公共依赖。已发布的独立脚本无需重打包。使用旧宿主或仅部署单个脚本时，请沿用默认构建。

### 属性、事件和卸载

打包器把元件封装为 Custom Element。Viewer 在挂载前写入 `widgetProps` 和 `widgetListeners`。属性或监听改变时，Viewer 调用元件的 `refreshWidget()`，保留原实例。老版 Vue 2 包继续使用原刷新方式。

| 框架 | 向宿主监听器提交 commit 事件 | 清理订阅和定时器 |
| --- | --- | --- |
| Vue 2 | `this.$emit("commit", value)` | `beforeDestroy` |
| Vue 3 | `emit("commit", value)` | `onBeforeUnmount` 或 `beforeUnmount` |
| React | `props.onCommit?.(value)` | `useEffect` 返回清理函数 |

宿主监听器用于组件回调。触发已绑定的业务流程仍使用 `window.widgetHost.emit`。表格中的回调只在宿主提供相应监听器时生效。Vue 3 和 React 将监听器名称首字母大写并加上 `on`，例如 `commit` 对应 `onCommit`。

### 验证

安装 Viewer、元件打包工具、Playwright 和 Chromium 后，在仓库根目录运行 `python scripts/test_widget_runtimes.py`。测试在临时目录构建 Vue 3 和 React 样例，载入 Vue 2 兼容样例，使用 Viewer 加载器在同一页面检查更新、移除与恢复监听、卸载和重新挂载。

在 Viewer 目录执行 `node lab/webpack.cjs` 后，运行 `python lab/test.py "$WIDGET_ARCHIVE" lean ../maps-flexible-kanban-widgets/dist/import`，可在同一页验证新旧两套通用元件。两个目录均需包含 11 个元件和对应的 `manifest.json`。
