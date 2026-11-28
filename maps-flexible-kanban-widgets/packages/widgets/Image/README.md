# Image

独立 widget。显示一张图，优先级：事件 `listen` → 属性 `src` → 属性 `placeholder`。

`src` / `placeholder` 都可以填 URL 或 `data:image/...;base64,...`（裸 base64 也会自动补前缀）。

`border` 填 CSS 简写，如 `1px solid #2A4A66`；空即无边框。

```bash
npm run build -- --include=Image
```
