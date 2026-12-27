# Linux Desktop 构建与原生测试

使用官方 glib 0.22.11，无本地补丁和源码副本。Tauri 2.13.1 及相关正式版依赖 见 [UPSTREAM-DEPENDENCIES.json](UPSTREAM-DEPENDENCIES.json)。系统仍为 GTK 3 / WebKitGTK 4.1。

环境：Ubuntu 24.04、Rust 1.98.1、Node 24.22.3、Python 3.12。

```bash
sudo apt-get update
sudo apt-get install -y libwebkit2gtk-4.1-dev webkit2gtk-driver libayatana-appindicator3-dev librsvg2-dev patchelf xvfb xauth dbus-x11
python3 scripts/check_desktop_dependencies.py
(cd maps-flexible-kanban-desktop && npm ci --ignore-scripts && npm run build)
cargo build --release --locked --features tauri/custom-protocol --manifest-path maps-flexible-kanban-desktop/src-tauri/Cargo.toml
cargo install --version 2.2.0 --locked tauri-driver
dbus-run-session -- xvfb-run -a python3 scripts/test_desktop_native.py --binary "$PWD/maps-flexible-kanban-desktop/src-tauri/target/release/maps-flexible-kanban-desktop" --driver "$HOME/.cargo/bin/tauri-driver" --artifacts /tmp/panelion-native-checks
```

原生回归覆盖远程看板、真实 IPC、重复打开设置、当前页面保存、重启恢复、内联脚本 CSP 拒绝、404 状态页及导航，并拒绝 GTK 警告和 panic。测试自动使用临时用户目录与本地示例服务器。

Linux CI 分别用 Xvfb 和无头 Weston 运行同一组用例。在独立 Wayland 会话中，移除命令中的 `xvfb-run -a` 并为测试脚本加上 `--backend wayland`。两种环境均使用软件渲染。

桌面目录变更时，`Desktop packages` 使用 Windows 与 macOS 原生构建环境验证配置路径和安装包结构。Windows 生成 NSIS 安装包，macOS 生成应用程序包。实机安装、升级、卸载与 GPU 验收见 [#7](https://github.com/SUGE2016/panelion/issues/7)。
