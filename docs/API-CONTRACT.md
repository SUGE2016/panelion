# HTTP API 契约

业务接口以服务实际导出的 OpenAPI 为准。开发和拉取请求共用 `python scripts/check.py`。认证回归在隔离环境读取 `/v3/api-docs`，只在临时目录保留契约。Spectral CLI 6.17.1 校验结构和[命名规则](../scripts/spectral.yaml)，并执行正反例。单独检查可运行 `python scripts/check_api.py /path/to/openapi.json` 和 `python scripts/test_api_rules.py`。首次执行需要 npm 获取检查工具。

## 新增业务接口

- 使用 `/api/v1/model-versions/{versionId}` 这样的资源路径。版本号为正整数，静态段和查询参数名小写，单词间用短横线。集合使用复数名词，路径变量和 operationId 使用 lowerCamelCase。资源 ID 保持原值，按单个路径段编码。
- 方法、条件请求与状态码遵循 [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html)。同一集合分别用 GET 查询和 POST 创建，分页使用查询参数。异步操作可建模为有状态的任务资源，返回任务标识和查询地址。
- [RFC 3986](https://www.rfc-editor.org/rfc/rfc3986.html) 定义 URI 组成与编码。命名采用项目约定，参考 [Zalando RESTful API Guidelines](https://opensource.zalando.com/restful-api-guidelines/)。协议规定的固定端点沿用对应标准。

## 评审与迁移

Spectral 的 error 级诊断阻断检查。自动规则覆盖静态段、版本前缀、路径变量、查询参数名、常见动作段和 operationId 必填。评审确认词义和单复数、方法语义、鉴权、幂等、错误模型、敏感信息及调用方兼容。检查范围仅覆盖服务导出的接口，提交者须确认新路由已进入契约。

[兼容记录](../scripts/api-legacy.txt)按规则、HTTP 方法、路径和相关参数名精确匹配。新增方法或参数单独检查。移除旧接口或完成迁移时，同步删除失效记录。禁止用整段前缀豁免或直接重建记录。协议确需例外时，提交依据、范围、维护人和回归测试，随 PR 评审。

旧入口和新入口在兼容期内复用同一业务逻辑和授权策略。写操作保持幂等，禁止双写验证。记录客户端迁移情况后再按弃用计划移除旧路径。
