# Maven 插件依赖检查

`python scripts/audit_dependencies.py --fail-on-high` 同时扫描插件的完整解析依赖与实际构建加载类路径，包含 POM 中的版本覆盖。结果写入 `artifacts/dependency-audit.json`。

父 POM 的 pluginManagement 为未启用插件提供默认配置；这些模板与实际执行的插件分开统计。新声明插件或 profile 未得到执行验证、依赖解析缺失、覆盖未生效或类路径为空均使检查失败。相关回归由 `scripts/test_dependency_audit.py` 执行。

本项目启用 Clean、Compiler、Dependency、Jar、Resources、Surefire 与 Spring Boot 插件，版本以 `maps-flexible-kanban-service/pom.xml` 为准。没有增加漏洞忽略名单。构建规范见 [BUILD-DEPENDENCIES.md](BUILD-DEPENDENCIES.md)。
