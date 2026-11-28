# 变更摘要

## 首次源码发布

提供 Viewer、Service、11 个通用元件、Manager、CLI/MCP、Desktop、Android、OIDC IdP 和 s3box，以及可发布并交互的通用生产看板。

- 鉴权：业务 API 默认要求登录，限制注册权限，补齐令牌失效、跨服务令牌与 OIDC 流程检查。
- 文件与存储：限制路径、上传并发、对象大小及 ZIP 解压预算，保留超限时的原有对象。
- 客户端：Android 桥接按来源和主框架隔离、收紧备份范围；Desktop 本地页面启用 CSP，修正 GTK 主线程调用及标题栏创建时机。
- 依赖：后端迁移到 Spring Boot 4 / Spring 7；Desktop 固定官方 Tauri GTK 升级提交，使用官方 glib 0.22.11，移除本地补丁和源码副本；删除闲置 opener 及 46 个 Cargo 包。
- 可维护性：清理 Manager 历史 lint 警告，补齐类型、并发请求与边界回归；统一模块元信息、许可证、构建入口和 CI。
- 文档与示例：完整模拟看板、启动说明、升级回退、测试矩阵及剩余问题。

当前限制见 [KNOWN-ISSUES.md](KNOWN-ISSUES.md)。各模块保留独立版本与现有构件坐标。
