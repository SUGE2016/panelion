# 第三方软件许可

本包自有模块适用 `LICENSE.zh-CN.md`。以下组件继续适用原有许可，已有许可权利保持有效。

| 组件 | 许可与说明 |
|---|---|
| s3box | Apache-2.0；原文见 `s3box/LICENSE` |
| Viewer 附带的 React 18.3.1 / React DOM 18.3.1 运行时 | MIT；原文见 `third-party-notices/react-LICENSE.txt`、`react-dom-LICENSE.txt` |
| Viewer 按需加载的 [vue-patched](https://github.com/bio/vue-patched) 2.7.16-patch.3 运行时 | MIT，原文见 `third-party-notices/vue-patched-LICENSE.txt` |
| Viewer 附带的 Vue 3.5.46 运行时 | MIT；原文见 `third-party-notices/vue3-LICENSE.txt` |
| Maven Wrapper、Gradle Wrapper | Apache-2.0；保留脚本原声明，许可原文见 `third-party-notices/Apache-2.0.txt` |
| Apache Commons Lang 3 | Apache-2.0；Maven 公共依赖，由 Spring Boot 依赖管理固定版本；许可原文见 `third-party-notices/Apache-2.0.txt` |
| hqit-plugin | 已安装 npm 包声明 MIT；作为外部依赖获取，源码包未捆绑 node_modules |

其他 npm、Maven、Cargo、Python、Android 依赖按各自原有许可证使用。`DEPENDENCIES.json` 记录直接 npm 依赖的实际安装版本与包内许可字段，完整版本约束见各模块的依赖清单和锁文件。

Desktop 使用官方 glib 0.22.11（MIT），由 Cargo 下载；源码包不再包含 glib 副本。Tauri 及相关依赖的正式版本见 UPSTREAM-DEPENDENCIES.json。
