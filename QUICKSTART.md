# 快速启动

## 运行完整示例

以下命令在 Linux / WSL 执行。准备 JDK 17、Node 24.22.3、Python 3.12 和 Rust 1.98.1。先在仓库根目录构建三个必要模块：

```bash
(cd maps-flexible-kanban-service && sh mvnw test package)
cargo build --release --locked --manifest-path s3box/Cargo.toml
(cd maps-flexible-kanban-viewer && CYPRESS_INSTALL_BINARY=0 npm ci)
cp maps-flexible-kanban-viewer/vue.config.local.js.example maps-flexible-kanban-viewer/vue.config.local.js
```

生成仅用于本地示例的随机凭据，写入 Git 已忽略的 `.env.demo`。此命令只创建新文件，不覆盖已有配置：

```bash
umask 077
python3 - <<'PY'
import base64, secrets
values = {
    "KANBAN_ADMIN_PASSWORD": secrets.token_urlsafe(24),
    "KANBAN_AUTH_SECRET": base64.b64encode(secrets.token_bytes(32)).decode(),
    "S3_ACCESS_KEY": secrets.token_hex(12),
    "S3_SECRET_KEY": secrets.token_urlsafe(32),
}
with open(".env.demo", "x") as f:
    for key, value in values.items():
        f.write(f"export {key}='{value}'\n")
PY
```

分别打开三个终端，都从仓库根目录开始：

**终端一：对象存储**

```bash
. ./.env.demo
./s3box/target/release/s3box --bind 127.0.0.1:9000 \
  --data-dir ./local-data/objects \
  --access-key "$S3_ACCESS_KEY" --secret-key "$S3_SECRET_KEY"
```

**终端二：业务服务**

```bash
. ./.env.demo
cd maps-flexible-kanban-service
java -jar target/maps-flexible-kanban-2.1.0.jar --server.address=127.0.0.1
```

**终端三：Viewer**

```bash
cd maps-flexible-kanban-viewer
NODE_OPTIONS=--openssl-legacy-provider npm run dev
```

等待服务完成启动。在第四个终端的仓库根目录创建示例：

```bash
. ./.env.demo
python3 examples/create_demo.py
printf '本地管理员密码：%s\n' "$KANBAN_ADMIN_PASSWORD"
```

打开 <http://127.0.0.1:9081/#/login>，使用 `admin` 和上述本地密码登录，进入“通用生产看板”。点击“模拟下一批”查看指标更新。终止各终端进程即可停止服务；本地数据库和对象文件保留。

默认端口为 Service 8010、s3box 9000、Viewer 9081。完整示例无需启动 Manager、Desktop、Android 或 IdP。详情见 [示例说明](examples/README.md)。

## 环境与构建

示例命令适用于 Linux / WSL。Viewer、Manager 使用 Node 24.22.3 验证；Widgets、Desktop 同样使用 Node 24.22.3 验证。Service 和 Android 使用 JDK 17；Service 编译与运行均要求 Java 17 或更新版本（Spring Boot 4 / Spring 7）。Rust 验证版本为 1.98.1。IdP 使用 Python 3.12。

各命令在对应模块目录内执行：

| 模块 | 命令 |
|---|---|
| Viewer | `CYPRESS_INSTALL_BINARY=0 npm ci --registry=https://registry.npmmirror.com`，再执行 `NODE_OPTIONS=--openssl-legacy-provider npm run build` |
| Manager | `HUSKY=0 npm ci --ignore-scripts --registry=https://registry.npmmirror.com`，再执行 `npm run build` |
| Widgets | `npm ci --prefix build/pack --legacy-peer-deps --registry=https://registry.npmmirror.com`，再执行 `npm run build:zip` |
| Service | `sh mvnw test package` |
| CLI/MCP | `python3 -m unittest discover -s tests -v` |
| Desktop | `npm ci --registry=https://registry.npmmirror.com`，再执行 `npm run build`；补齐目标平台 Tauri 依赖后执行 `npm run tauri build` |
| Android | 配置 `JAVA_HOME`、`ANDROID_HOME`，执行 `sh gradlew assembleDebug --no-daemon` |
| s3box | `cargo build --release --locked` |
| IdP | `python3 -m venv .venv`，再执行 `.venv/bin/pip install -r requirements.lock.txt` |

Desktop 的系统开发库由使用者自行安装。Ubuntu 24.04 可执行 `sudo apt install libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev patchelf`。完整平台环境按 [Tauri 系统依赖说明](https://v2.tauri.app/start/prerequisites/#linux) 配置；源码包不包含系统开发库。

## 最短运行方式

1. **后端**：在 Service 目录启动 `java -jar target/maps-flexible-kanban-2.1.0.jar`。地址为 `http://127.0.0.1:8010/flexible-kanban`，默认使用新建的本地 SQLite 数据库。首次启动自动创建 admin 并在本机日志中给出随机密码；也可用 `KANBAN_ADMIN_PASSWORD` 指定。设置稳定的 `KANBAN_AUTH_SECRET` 可在重启后保留会话签名密钥。
2. **Viewer**：在 Viewer 目录执行 `cp vue.config.local.js.example vue.config.local.js`，再执行 `NODE_OPTIONS=--openssl-legacy-provider npm run dev`。访问 `http://127.0.0.1:9081/#/login`，使用上述 admin 账号登录。
3. **Manager**：在 Manager 目录执行 `npm run dev`，访问 `http://127.0.0.1:5177/manager/#/widgets`。需要从 Viewer 壳层进入时，在后端设置 `KANBAN_MANAGER_BASE=http://127.0.0.1:5177/manager/`，或在 Viewer 设置中添加相应嵌入入口。

元件文件导入需要对象存储。在 s3box 目录执行以下命令，并让 Service 的 `S3_ACCESS_KEY`、`S3_SECRET_KEY` 与启动 s3box 使用的两个值一致：

```bash
./target/release/s3box --bind 127.0.0.1:9000 --data-dir ./data \
  --access-key "$S3_ACCESS_KEY" --secret-key "$S3_SECRET_KEY"
```

这两个环境变量由使用者设置，包内不提供真实凭据。Service 默认 S3 地址为 `http://127.0.0.1:9000`，默认 bucket 为 `flexible-kanban`。通用元件包由 Widgets 的 `dist/import.zip` 导入 Manager。

CLI 的入口为 `python3 kanban --help`，MCP 入口为 `python3 kanban mcp`。CLI 登录参数与应用操作见命令帮助。

IdP 为可选组件：在其目录执行 `.venv/bin/uvicorn app:app --host 127.0.0.1 --port 8090`。通过 `IDP_USERS`、`IDP_SECRET`、`IDP_CLIENTS`、`IDP_ISSUER` 设置用户、密钥和回调地址；后端通过 `KANBAN_AUTH_SSO_*` 环境变量配置接入。未设置用户时仅在本机生成临时初始账号。源码包未包含历史 IdP 密钥。

Desktop 和 Android 启动后需设置实际 Viewer 地址。Android 中的现场地址与预设凭据已清空或改成本机示例；实机访问时应填写它可访问的服务地址。


## 通用看板

服务、对象存储和 Viewer 启动后，在仓库根目录运行 `python3 examples/create_demo.py`，输入管理员密码。脚本创建、发布并启用包含模拟指标、产线进度、任务表和交互按钮的完整看板。详见 [示例说明](examples/README.md)。

## 资源限制

s3box 默认单对象 64 MiB、并发上传 4、连接 64、上传读入超时 60 秒、连接最长存活 120 秒。分别使用 `--max-object-bytes`、`--max-uploads`、`--max-connections`、`--upload-timeout-seconds`、`--connection-timeout-seconds` 配置，均须大于零。对应环境变量见 s3box README。达到上传并发限制返回 SlowDown，连接超限直接关闭新连接。

应用包导入最多 2048 个 ZIP 条目、单条目解压 16 MiB、合计解压 64 MiB；超限返回 HTTP 413。默认 prd 配置还限制压缩上传文件为 30 MiB。

## MySQL 与 PostgreSQL

将 `KANBAN_DB` 设置为 `mysql` 或 `postgres`，同时设置 `KANBAN_DB_URL`、`KANBAN_DB_USER`、`KANBAN_DB_PASSWORD`。连接信息由部署环境提供。`KANBAN_DDL_AUTO` 默认为 `update`；生产升级先按 [升级与回退](UPGRADE.md) 备份和验证。

### OIDC client compatibility

The default scopes are "openid profile". Set KANBAN_AUTH_SSO_SCOPES to match the registration.
With KANBAN_AUTH_SSO_CLIENT_AUTH_METHOD=auto, public clients use PKCE without a secret.
Confidential clients use Basic unless discovery advertises only POST for secrets.
If both methods are advertised, set client_secret_post explicitly for POST clients.

### Shared realtime streams

Each connection uses one writer and a 128-message queue. The default concurrent writer limit is
128 per process. Set kanban.realtime.max-clients according to the expected number of open tabs.
When the queue fills the subscriber disconnects. Reconnection restores the latest value for each
application, instance and event in sequence order. Intermediate updates are not replayed.

## 发行构建

合入后在 GitHub Actions 选择 Release candidates，指定 main。确认运行的提交与待发布提交一致，且核心检查通过。下载同一次运行的 distribution、windows-nsis 和 android-unsigned。工作流只有读取权限。

1. 在空目录解压 distribution，用 `sha256sum -c SHA256SUMS` 验证六个文件。
2. 将 Windows 安装包复制为 `panelion-2.1.0-windows-x64-setup.exe`。使用本地发布密钥和 Android SDK 的 `apksigner sign` 生成 `panelion-2.1.0-android.apk`，用 `apksigner verify --verbose --print-certs` 核对证书，确认与上次正式版一致。密钥始终留在签名环境。
3. 在同一提交的仓库根目录执行 `python scripts/release.py finalize <发行目录>`，校验文件清单并生成最终 SHA256SUMS。复核安装、登录、元件清单和 CLI 后，将八个文件与校验清单上传至对应提交的 GitHub Release 草稿，复核摘要后发布。

文件名中的版本取自 PROJECT-METADATA.json 的 release_version。
