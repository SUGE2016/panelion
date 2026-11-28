# Select

从候选里选值交给页面，和 TextInput 同属输入件。

- 静态候选：属性 `options`（JSON，`[{ "key", "value" }]`）
- 动态候选：属性 `listen` 一个结果事件；payload 为数组或 `{ options, current }`
- 没配静态候选时 emit `init`，由页面事件绑 handler 取数
- 选中变化：`setValue` + emit `change`

```bash
npm run build -- --include=Select --zip
```
