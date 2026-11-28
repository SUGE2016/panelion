# Desktop 依赖与窗口行为

Desktop 采用官方 GTK/glib 依赖链，完整提交固定于 [UPSTREAM-DEPENDENCIES.json](UPSTREAM-DEPENDENCIES.json)。不附带 glib 源码，不使用本地 glib 覆盖。

未使用的 opener 插件、权限及其 D-Bus 依赖链已删除。看板窗口先隐藏创建，在主线程安装标题栏后显示；已有标题栏直接复用，保留按钮与回调。

依赖检查阻止旧 glib、opener 依赖链及实际构建中的 chrono 回流。chrono 锁文件通知的上游原因及处理方式见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。原生构建与测试见 [UPSTREAM-GTK-VALIDATION.md](UPSTREAM-GTK-VALIDATION.md)。
