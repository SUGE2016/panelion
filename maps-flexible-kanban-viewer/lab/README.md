# Viewer 的 Vue 2 按需加载验证

在 Viewer 目录使用项目锁定的依赖、Python Playwright 和 Chromium。已有通用元件归档时，将 WIDGET_ARCHIVE 指向含原始 manifest.json 和 11 份脚本的目录。新编译的元件可单独验证。

```sh
npm ci
widgets=../maps-flexible-kanban-widgets
npm ci --prefix "$widgets/build/pack" --legacy-peer-deps
npm run build --prefix "$widgets"
node lab/webpack.cjs
python3 lab/test.py "$widgets/dist/import" lean
npm run build --prefix "$widgets" -- --shared-ui --output dist/shared
python3 lab/test.py "$widgets/dist/shared" lean
if [ -n "$WIDGET_ARCHIVE" ]; then
  python3 lab/test.py "$WIDGET_ARCHIVE" lean "$widgets/dist/import"
fi
npm run test:unit -- --reporter dot
```

独立入口复用 Viewer 的宿主接口、注册表、脚本解析与运行时加载器。测试用内存状态和事件总线替代页面业务数据。新包检查卡片和表格交互、日期范围、跨页隔离、开关和全屏，并确认全程不请求 Vue 2。使用旧包归档时，Chromium 故意中断第一次 Vue 2 请求。并发重试只应成功加载一次。随后验证旧包的显示、交互、卸载和重挂。

| 模式 | 内容 | 适用范围 |
| --- | --- | --- |
| core | Vue 2 全构建，附全局变量映射 | 6 个基础元件 |
| lean | Vue 2、选定的 Element UI 控件与样式、旧接口 | 11 个分发元件 |
| vue2 | Vue 2、完整 Element UI 与旧接口 | 同一组 11 个元件的对照 |

## 完整 Viewer

在 Linux 或 WSL 中执行。使用上面的 Viewer 依赖和构建产物，并准备仓库测试所需的 Service JAR、s3box 和 Playwright Chromium。可用 KANBAN_TEST_JAR 和 KANBAN_TEST_S3 指定本地构建产物的绝对路径。

```sh
npm run build
python3 lab/verify.py "$widgets/dist/import"
if [ -n "$WIDGET_ARCHIVE" ]; then python3 lab/verify.py "$WIDGET_ARCHIVE"; fi
python3 lab/size.py --check dist
```

默认构建使用 Vue 3 兼容模式及精简的 Vue 2 运行时。需要与旧宿主对照时，可将 `KANBAN_VIEWER_DIST` 指向旧版构建目录，在 `verify.py` 的归档目录参数后加 `--native`。

verify.py 使用临时 Service、对象存储和独立数据库。登录失败提示、拒绝访问和外部嵌入站点使用受控响应，其余登录、应用创建、发布、元件下载和设置读写使用真实服务。测试结束后临时实例退出。

图表测试使用另外两个测试元件。原宿主先打开柱状图，再模拟 X6 下载中断和重试。兼容宿主先打开流程图，再模拟 ECharts 下载中断和重试。两组都检查实际 SVG、X6 节点、Vue Shape 注册与换页后的请求次数。安装打包器依赖并执行 Viewer 构建后，运行 `python3 ../scripts/test_widget_runtimes.py` 可另行验证打包器传递依赖声明及三个框架同页挂载。
