# Linux Desktop 构建与原生测试

使用官方 glib 0.22.11，无本地补丁和源码副本。Tauri 官方 GTK 升级提交与 7 个固定 crates 见 [UPSTREAM-DEPENDENCIES.json](UPSTREAM-DEPENDENCIES.json)。系统仍为 GTK 3 / WebKitGTK 4.1。

环境：Ubuntu 24.04、Rust 1.98.1、Node 24.22.3、Python 3.12。

```bash
sudo apt-get update
sudo apt-get install -y libwebkit2gtk-4.1-dev webkit2gtk-driver libayatana-appindicator3-dev librsvg2-dev patchelf xvfb xauth dbus-x11
python3 scripts/check_desktop_dependencies.py
(cd maps-flexible-kanban-desktop && npm ci --ignore-scripts && npm run build)
cargo build --release --locked --features tauri/custom-protocol --manifest-path maps-flexible-kanban-desktop/src-tauri/Cargo.toml
cargo install --git https://github.com/tauri-apps/tauri --rev 8cbd4f2001a40ee84c444fa94f3eca8f7d48b174 --locked tauri-driver
dbus-run-session -- xvfb-run -a python3 scripts/test_desktop_native.py --binary "$PWD/maps-flexible-kanban-desktop/src-tauri/target/release/maps-flexible-kanban-desktop" --driver "$HOME/.cargo/bin/tauri-driver" --artifacts /tmp/panelion-native-checks
```

原生回归覆盖远程看板、真实 IPC、重复打开设置、当前页面保存、重启恢复、内联脚本 CSP 拒绝、404 状态页及导航，并拒绝 GTK 警告和 panic。测试自动使用临时用户目录与本地示例服务器。

Xvfb 使用软件渲染，未覆盖 GPU / Wayland。Windows/macOS 和安装包验证范围见 [GitHub Issues](https://github.com/SUGE2016/panelion/issues)。
