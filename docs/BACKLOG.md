# 待处理事项

## 今日完成（7/18）

- [x] ExamPaperSection — DTO + VO + 权限校验（增删改走父级写权限，查缺读权限待补）
- [x] LearnerProfile + TutorProfile — 加 visibility 字段
- [x] Course / Clazz / ExamPaper Controller — DTO 防护
- [x] Profile Controller — 本人可编辑自己资料
- [x] Schema — student/teacher 加 visibility 列
- [x] `HttpMessageNotReadableException` handler
- [x] `GlobalExceptionHandler` 整理

### 今日改动文件

```
pojo/entity/LearnerProfile.java      — +visibility, -nickname
pojo/entity/TutorProfile.java        — +visibility
pojo/dto/LearnerProfileDto.java      — 安全字段
pojo/dto/TutorProfileDto.java        — 安全字段
pojo/dto/ExamPaperSectionDto.java    — 去 examPaperId/createdAt
pojo/dto/CourseDto.java              — 安全字段
pojo/dto/ExamPaperDto.java           — 安全字段
pojo/vo/ExamPaperSectionVo.java      — 精简返回
controller/LearnerProfileController  — DTO + 本人可编辑
controller/TutorProfileController    — DTO + 本人可编辑
controller/CourseController          — DTO
controller/ClazzController           — DTO
controller/ExamPaperController       — DTO
service/ExamPaperSectionService      — DTO入/VO出+CurrentUser
service/impl/ExamPaperSectionServiceImpl — 权限校验父级Paper
sql/schema.sql                       — student/teacher +visibility
docs/BACKLOG.md                      — 本文档
```

## 题库系统 — 下一步

- [ ] ExamPaperSection.selectByExamPaperId — 补读权限校验
- [ ] 快照表 4 张 — 各建 Entity + Mapper
- [ ] ExamPaperSection → 快照选题入库：`POST /api/exam-papers/{paperId}/sections/{sectionId}/questions` — 从题库复制到快照表
- [ ] 快照模型：source_question_id 可空、所有试题字段全量复制、knowledge_point_ids 存 JSON 快照
- [ ] 更新 ExamPaper.total_score

## 权限模块

- [ ] LearnerProfile / TutorProfile — list 加 DataPermissionUtils
- [ ] LearnerProfile / TutorProfile — DTO 加 visibility

## 已知问题（未修复）

- [ ] `ExamPaperSection.selectByExamPaperId` — 只验存在，没验读权限。学生能看到私有试卷的 section 结构
- [ ] `LearnerProfile` 冗余 `nickname` — Account 里已有。保留的话两边不同步会不一致
- [ ] `LearnerProfile` 冗余 `email`/`phone` — Account 里已有，同样存在不一致风险。保留的理由是 Profile
  是公开联系方式，跟登录用途不同，但当前没做区分
- [ ] Course / Clazz 没有 visibility 字段 — 目前只能靠 `@PreAuthorize` 角色拦截，无法做细粒度的公开/机构范围控制
- [ ] Profile 的 visibility 只在实体里加了，Service 的 `listVisible` 还没实现
- [ ] Controller 里 `@RequestAttribute("accountId")` 各处都在用，但没统一做空值保护 — 如果 Filter 没设这个属性会 NPE
- [ ] `ExamServiceImpl.listVisible` — LEARNER 分支为空，学生只能看到空列表
- [ ] `QuestionMapper.xml` 的 UNION ALL — 四个题型各自的知识点/课程子查询是硬编码的 `WHERE kp.name LIKE`，不能用索引

## 后续

- [ ] DTO 加 `@Valid` 校验
- [ ] Hashids ID 防遍历
- [ ] 组卷 → 作答 → 自动评分 → AOP 审计 → 测试
