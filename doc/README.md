# Exam System 文档

| 用途 | 入口 |
| --- | --- |
| 启动服务及了解代码 | [运行说明](../README.md) · [模块与代码包](./development/模块与代码包.md) · [服务拆分与启动](./development/服务拆分与启动.md) |
| 调用接口或导入调试工具 | [接口规则与示例](./api/README.md) · [OpenAPI 3.0.3 JSON](./api/openapi.json) |
| 查现行规则 | [设计基线](./data-design/设计基线.md) · [权限模型 v0.8](./model/README.md) · [数据设计总览](./data-design/数据设计总览.md) |
| 查讨论过程、备选方案和原话 | [讨论方案索引](./讨论方案索引.md) · [业务设计分册](./business/README.md) |
| 查验收与实现状态 | [开发进度](./development/开发进度.md) · [业务验收场景](./business/业务验收场景.md) · [数据操作核对](./data-design/预期操作核对.md) |

## 按业务找实现

| 主题 | 实现文档 |
| --- | --- |
| 机构层级和身份 | [成员划分继承](./development/成员划分继承.md) |
| 空间、目录及资源引用 | [空间访问控制](./development/空间访问控制.md) · [资源交接契约](./model/资源持有、访问与归档交接契约.md) |
| 题库和附件 | [题库业务实现](./development/题库业务实现.md) |
| 组卷和快照 | [组卷业务实现](./development/组卷业务实现.md) · [试卷结构与整卷快照](./development/试卷结构与整卷快照.md) |
| 考试和作答 | [考试创建与发布](./development/考试创建与发布.md) · [考生作答与交卷](./development/考生作答与交卷.md) |
| 阅卷、成绩、归档与自测 | [自动评分与阅卷成绩](./development/自动评分与阅卷成绩.md) · [正式考试归档与权限核查](./development/正式考试归档与权限核查.md) · [自测设计](./business/刷题与自测设计.md) |

讨论稿说明当时设想，数据设计说明目标和约束，开发文档记录各批次的实现。涉及跨阶段变化时，业务规则以最新设计基线为依据，HTTP 路径和参数以当前导出的 OpenAPI 为准。
