# TextInput

独立 widget。普通文本框，回车 emit `submit`。USB 扫码枪是键盘楔入。

**空闲才收，不抢输入框。** 发布后全屏、焦点在画布或按钮上时，枪打进来进这个框（并留在框里显示）。焦点已经在别的 `input` / `textarea` 里时不截。一页只有一个空闲接收者。编辑态不听 window。

`hidden` 只把框做成视觉隐藏，格子仍可点。下一枪开始时再清掉上次编号。

```bash
npm run build -- --include=TextInput
```
