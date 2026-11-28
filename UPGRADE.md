# 升级与回退

后端运行环境为 Java 17 或更新版本。升级前保留旧版可执行文件、数据库备份、对象存储目录及部署环境配置；配置中的密钥由部署者保管。

## 升级顺序

1. 停止业务写入与旧后端。确认备份可读取，保留数据库与对象存储的一致快照。
2. 在独立目录恢复数据库副本，用新 JAR 和同一认证签名密钥启动，验证登录、应用/页面/元件、上传下载、筛选、发布和应用包导入导出。
3. 将正式部署切换至新 JAR。核对原数据和客户端配置，保留旧环境及备份直到验收完成。

SQLite 可在后端停止后执行 `sqlite3 kanban.db ".backup 'backup/kanban.db'"`。MySQL 使用一致性逻辑备份或存储快照；PostgreSQL 使用 `pg_dump` 或存储快照。备份目录由部署者创建，密码通过交互或受保护的环境配置提供。

## 回退

停止新后端，将升级前备份恢复到独立数据库或目录，再让旧 JAR 指向该恢复副本。对象存储和环境配置一同恢复至匹配状态。回退会舍弃升级后的业务变更，需先确认是否需要另行导出这些变更。

## 已验证的升级范围

`test_database_upgrade.py` 使用前一候选版的 Spring Boot 2.2.8 JAR 创建合成数据，再切换到当前 Spring Boot 4.0.10。覆盖 SQLite、MySQL 8.0、PostgreSQL 16：保留已有 JWT、管理员、元件组、发布应用、页面和元件引用，完成修改与重启。SQLite 另验证备份恢复后旧版重新读取原数据。

测试不读取现场数据库。生产库的自定义索引、外部数据库权限、存量数据差异及外部业务集成仍应在部署副本中验收。MySQL/PostgreSQL 的备份恢复操作未纳入自动回退测试。

```bash
export KANBAN_BASELINE_JAR=/absolute/path/to/previous-release.jar
export KANBAN_TEST_S3=/absolute/path/to/s3box/target/release/s3box
python scripts/test_database_upgrade.py
```

数据库测试需要 Docker；只创建带 `kanban-isolated-test=true` 标签的临时容器并在结束后删除。端口绑定本机回环地址，不使用已有数据库服务。
