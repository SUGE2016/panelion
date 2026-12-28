# Viewer 的 Vue 2 按需加载验证

在 Viewer 目录使用项目锁定的依赖、Python Playwright 和 Chromium。已有通用元件归档时，将 WIDGET_ARCHIVE 指向含原始 manifest.json 和 11 份脚本的目录。没有归档时可用同仓库的通用元件生成测试样本。

```sh
npm ci
if [ -z "$WIDGET_ARCHIVE" ]; then
  widgets=../maps-flexible-kanban-widgets
  npm ci --prefix "$widgets/build/pack" --legacy-peer-deps
  npm run build --prefix "$widgets"
  WIDGET_ARCHIVE="$widgets/dist/import"
fi
node lab/webpack.cjs
for profile in core lean vue2; do
  python3 lab/test.py "$WIDGET_ARCHIVE" "$profile" || exit 1
done
npm run test:unit -- --reporter dot
```

独立入口复用 Viewer 的宿主接口、注册表、脚本解析与运行时加载器。测试用内存状态和事件总线替代页面业务数据。Chromium 拦截本地静态文件请求，先挂载 Vue 3 和 React，再故意中断第一次 Vue 2 请求。并发重试只应成功加载一次。随后验证旧包的显示、交互、卸载和重挂。

| 模式 | 内容 | 适用范围 |
| --- | --- | --- |
| core | Vue 2 全构建，附全局变量映射 | 6 个基础元件 |
| lean | Vue 2、选定的 Element UI 控件与样式、旧接口 | 11 个分发元件 |
| vue2 | Vue 2、完整 Element UI 与旧接口 | 同一组 11 个元件的对照 |

## 完整 Viewer

在 Linux 或 WSL 中执行。使用上面的 Viewer 依赖和构建产物，并准备仓库测试所需的 Service JAR、s3box 和 Playwright Chromium。可用 KANBAN_TEST_JAR 和 KANBAN_TEST_S3 指定本地构建产物的绝对路径。

```sh
npm install --prefix lab/out/deps --ignore-scripts --no-audit --no-fund \
  vue@3.5.46 @vue/compat@3.5.46 @vue/compiler-sfc@3.5.46 element-plus@2.14.10
node_modules/.bin/vue-cli-service build --dest lab/out/native
node lab/compat.cjs lean
python3 lab/verify.py "$WIDGET_ARCHIVE" --native
python3 lab/verify.py "$WIDGET_ARCHIVE"
python3 lab/size.py lab/out/native lab/out/compat
```

默认构建保留 Vue 2 和原控件注册表。兼容构建只在 lab/out 下复制 Viewer 源码并切换编译器、vue-demi 和宿主控件注册表，消息提示使用 Element Plus。旧包由独立的 Vue 2 运行时挂载。可用 `node lab/compat.cjs vue2` 验证包含完整 Element UI 的运行时。

verify.py 使用临时 Service、对象存储和独立数据库。登录失败提示、拒绝访问和外部嵌入站点使用受控响应，其余登录、应用创建、发布、元件下载和设置读写使用真实服务。测试结束后临时实例退出。

图表测试使用另外两个测试元件。原宿主先打开柱状图，再模拟 X6 下载中断和重试。兼容宿主先打开流程图，再打开柱状图。两组都检查实际 SVG、X6 节点、Vue Shape 注册与换页后的请求次数。运行 `python3 ../scripts/test_widget_runtimes.py` 可另行验证打包器传递依赖声明及三个框架同页挂载。
