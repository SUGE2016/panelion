# maps-flexible-kanban-viewer

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## 浏览器与元件加载

JavaScript 和 CSS 共用 [Browserslist 配置](.browserslistrc)。构建采用支持 ES 模块的浏览器基线，旧版 IE 和早期安卓 WebView 不在目标范围内。工位部署时请用实际内核验证页面布局、输入和设备桥接。

登录页按需加载登录组件。进入应用外壳时，Viewer 在挂载看板或编辑器预览前注册 `window.X6` 和 `Vue.prototype.$echarts`，现有元件可沿用原接口。
