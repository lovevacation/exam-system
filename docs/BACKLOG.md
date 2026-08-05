# 待处理事项

## 已完成（7/18-19 权限重构）

- [x] Role / Permission / ProfileRoleRel / RolePermissionRel 四表模型
- [x] 种子数据 Role + Permission
- [x] JWT 去 role，加 profileId/institutionId/permissions
- [x] CurrentUser 去 role，加 profileId + permissions
- [x] `hasPermission(String code)` 方法
- [x] `DataPermissionUtils` — `hasPermission` 代替 switch Role
- [x] `ActionPermissionUtils` — `hasPermission` 代替 switch Role
- [x] 所有 Controller `hasRole/hasAnyRole` → `hasAnyAuthority`
- [x] XML Mapper 权限过滤 `role.name()` → `permissions.contains()`
- [x] Redis 简化：只存 `user:version:{id}`，不再缓存用户数据
- [x] CurrentUser 完全从 JWT 构建，不再走 buildCurrentUser

## 已知缺口

- [ ] **Profile 本人编辑** — `@PreAuthorize` 替换了 `checkProfileWritePermission`，学生/edit 自己资料的能力丢失。需要加 `PUT /api/learners/me` 或允许 `identity:*` 自编辑
- [ ] `AccountStatusRedis` / `buildCurrentUser` 死代码 — 删文件、接口方法、import
- [ ] `increaseJWT` — TODO 待改消息队列
- [ ] `ExamPaperSection.selectByExamPaperId` — 补读权限校验

## 题库系统

- [ ] 快照表 4 张 Entity + Mapper
- [ ] 选题入库 → 快照复制
- [ ] 组卷 → 作答 → 评分

## 后续

- [ ] DTO `@Valid` 校验
- [ ] Hashids ID 防遍历
- [ ] AOP 审计日志
- [ ] 单元测试
