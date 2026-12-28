# maps-flexible-kanban-viewer

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## 浏览器与元件加载

JavaScript 和 CSS 共用 [Browserslist 配置](.browserslistrc)。构建采用支持 ES 模块的浏览器基线，旧版 IE 和早期安卓 WebView 不在目标范围内。工位部署时请用实际内核验证页面布局、输入和设备桥接。

### 可选图表库

登录、应用列表和普通看板无需下载图表库。元件首次使用某个库时，Viewer 先加载对应资源，再调用元件的 `install`。同一文档内切换页面可复用已加载的库。下载失败后，重新进入该页面即可重试。

新元件在 `widget.json` 中用 `libraries` 声明所需库。例如 `"libraries": ["echarts"]` 只加载 ECharts。需要两者时填写 `["echarts", "x6"]`。元件可使用 `window.echarts` 或 `window.X6`，Vue 2 元件也可使用 `this.$echarts`。X6 同时注册 Vue Shape 插件。

旧包可沿用原脚本。Viewer 在 `install` 函数中识别常见的 `$echarts`、`window.echarts` 和 `X6` 引用。引用通过变量拼接、间接调用或字符串出现时，自动识别可能漏判或误判。可在部署的 `config.js` 中按元件原始标签指定依赖。

```js
window._config.widgetLibraries = {
  "kb-flow": ["x6"],
  "kb-summary": []
};
```

元件声明优先于部署配置，两者都缺省时才自动识别。空数组表示无需加载。仅接受上述两个库名。
