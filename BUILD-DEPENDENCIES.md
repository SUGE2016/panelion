# 构建依赖与安全检查

实际运行和构建依赖的高危、严重告警为 0；完整 npm 依赖图包含开发与测试依赖。原 23 条 Maven 插件元数据告警已逐项核验，严格检查通过；详见 MAVEN-PLUGIN-AUDIT.md。

## 兼容性调整

- Viewer 保持 Vue 2.6.14，升级 Vue CLI 5.0.9 与 Webpack 5；固定 Webpack 5.104.1 以兼容 mochapack 的内部接口。Vue 与模板编译器版本一致，Sass 使用 additionalData。移除无测试用例的 Cypress 插件与未使用的压缩插件；端到端测试继续使用 Playwright。
- Viewer 的开发服务器使用已修复版本，默认只监听 127.0.0.1；消息列表通过事件交回父组件更新，拖动列表使用 draggable 的 list 接口。
- Manager 使用 Vite 6.4.6、Vitest 4.1.12 与兼容的 Vue 插件。开发服务器默认只监听 127.0.0.1。CI 使用 Node 24.22.3。
- Service 使用 Maven 3.9.16，更新构建插件，并在插件类路径内覆盖受影响的 Commons、Plexus、HttpComponents 版本。应用依赖和业务 API 保持不变。
- Android 更新 AGP/Gradle，修复旧测试工具内嵌的 Protobuf 生成代码；启用 BuildConfig 生成，继续由 BuildConfig.DEBUG 控制 WebView 调试。具体版本以 build.gradle 与 wrapper 配置为准。

Viewer、Manager 与元件打包器统一使用 Axios 1.23.0 和 ECharts 6.1.0。Manager 的类型检查显式加载 Node 类型，元件打包器使用 jsdom 18。Viewer 与元件打包器仍依赖 Vue 2 及配套模板编译器，相关公告见 [#3](https://github.com/SUGE2016/panelion/issues/3)。完整审计保留这些依赖。

## 验证

`python scripts/check.py` 执行核心 CI，包含新增的 3 项消息状态测试、8 项开发服务器 HTTP 测试和 10 项审计范围回归。HTTP 测试验证正常首页、恶意 Host 拒绝、跨源读取权限和私有文件访问。

`python scripts/audit_dependencies.py --fail-on-high` 扫描完整 npm 图、运行依赖和实际构建依赖，同时执行后端测试打包、Android JVM 测试与 APK 构建。报告保存至 artifacts/dependency-audit.json；任何查询或依赖解析失败均返回失败。

Maven 扫描包含所有保留插件的完整解析依赖和实际加载依赖，并验证本地声明与显式覆盖；任一证据缺失即失败。插件启用范围与扫描规则见 MAVEN-PLUGIN-AUDIT.md。

Android 跨源 iframe 隔离另在 Android 14 模拟器执行。前端升级参照 [Vue CLI 迁移说明](https://cli.vuejs.org/migrations/migrate-from-v4.html) 和 [Vitest 迁移说明](https://vitest.dev/guide/migration.html)。
