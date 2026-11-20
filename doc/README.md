# Exam System 文档

| 你要找什么 | 从这里开始 |
| --- | --- |
| 启动服务、查代码或核对已实现功能 | [开发与实现](./development/README.md) |
| 调用接口或导入调试工具 | [接口使用说明](./api/README.md) · [OpenAPI JSON](./api/openapi.json) |
| 查账号、题库、考试和个人学习规则 | [业务设计](./business/README.md) |
| 查权限、资源引用与归档契约 | [模型与契约](./model/README.md) |
| 查数据库条目、建表快照与迁移 | [数据设计](./data-design/README.md) |
| 查设计推演或验证脚本 | [设计验证](./verification/README.md) |
| 查后续计划与维护要求 | [待办](./待办.md) · [文档格式规范](./文档格式规范.md) |
| 追溯原始讨论、旧方案与评审 | [历史归档](./archive/README.md) |

当前服务行为以开发说明及对应代码和测试为依据。HTTP 请求以 OpenAPI 为接口入口，实际表结构以 Flyway 迁移为准。已确认的设计决定见 [设计基线](./data-design/设计基线.md)。
