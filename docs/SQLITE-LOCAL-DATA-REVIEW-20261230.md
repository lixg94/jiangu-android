# SQLite 本地数据层专项审查

**日期：** 2026-12-30  
**审查对象：** 见股 JIANGU PR #4，head `6234f5bfc48c0ed35187fbcd8d4bdcce5467d771`  
**审查范围：** 本地 SQLite 自选股持久化、schema 迁移、事务边界与测试覆盖。  
**审查结论：** 有可复用的事务性持久化基础，但不能据此认定本地数据层已完成验收。

## 已确认的优点

- 使用版本化 `SQLiteOpenHelper`，当前 schema version 为 4。
- 自选股记录与 outbox mutation 在同一数据库事务中提交。
- 活动证券通过 partial unique index 限制重复；outbox 具备操作类型约束和外键。
- 仪器测试覆盖数据库重开、v1/v2/v3 升级、同一记录 mutation 顺序、ack 顺序、远端旧 revision 防覆盖及冲突记录。

## 与本地优先路线的差距

1. 本地写入路径仍强制产生同步 outbox，领域实体含 `remoteRevision`；仓库接口把同步 mutation 写入作为 add/update/remove 的必备语义。本地 CRUD 不应依赖云同步模型。
2. 数据库包含 workspace account binding、sync cursor、remote conflict、远端 page apply 等云端专属状态，超出本地 MVP 所需范围。
3. 现有 `WATCHLIST-MVP.md` 要求用户控制的 export/import，但本次审查的数据库实现和测试中未见完整导出、导入、备份恢复闭环。
4. 未见数据库损坏/无法打开时保留原始数据并给出可恢复错误的实现与测试；不能把 SQLiteOpenHelper 默认行为视为已验收的恢复策略。
5. 迁移测试覆盖 v1-v3 升级数据保留，但仍需补充迁移失败回滚、索引/约束完整性、未知 schema 安全处理等证据。

## 验收要求

- 本 PR 收敛为最小 SQLite 本地模型与 CRUD；云端 revision/outbox/account/cursor/conflict 等推迟到独立后续 PR。
- 增加导出→导入往返、备份恢复、损坏数据库可恢复处理、迁移失败回滚、重复添加约束、事务中途失败无半成品等测试。
- 更新 `WATCHLIST-MVP.md` 与 `ARCHITECTURE.md`，使第一阶段不再要求云同步/outbox。
- 在 PR 评论提供删减/延期文件清单、迁移策略和测试证据。

## 治理结论

PR #4 不合并，main 不变。本审查不是合并批准。