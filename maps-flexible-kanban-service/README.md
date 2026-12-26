# maps-flexible-kanban-service

模块来源、构建与运行方式见上级目录 README.md 和 SOURCE-MANIFEST.json。

## 发布快照升级

升级前备份数据库，预留表锁时间。使用默认 `KANBAN_DDL_AUTO=update` 时，MySQL 和 PostgreSQL 首次启动会把 `panel_for_page_client` 中仍为 `varchar(255)` 的 `component_ids` 和 `styles_string` 扩为 `text`。SQLite 无需改表。

由 DBA 管理表结构时，在启动新版服务前检查列类型，仅对仍为 `varchar(255)` 的列执行对应变更。

```sql
-- PostgreSQL
ALTER TABLE panel_for_page_client
  ALTER COLUMN component_ids TYPE text,
  ALTER COLUMN styles_string TYPE text;
```

```sql
-- MySQL
ALTER TABLE panel_for_page_client
  MODIFY COLUMN component_ids text,
  MODIFY COLUMN styles_string text;
```

升级后打开已有应用，核对已发布面板的元件顺序和样式。MySQL 的 `TEXT` 每列最多容纳 65,535 字节。
