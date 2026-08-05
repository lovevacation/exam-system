# 在线考试系统 — 功能清单

## 一、认证授权

### 1.1 注册

- 用户填写 username + password + role，可选 name/phone/email
- 系统校验用户名唯一性，BCryptw 编码密码后写入 account 表
- 根据 role 自动创建对应的 teacher / student / admin profile

### 1.2 登录

- 客户端 JSON body 传 username + password
- Controller 调 AuthenticationManager 验证 → 通过后签发 JWT
- JWT 包含: jti(UUID)、username、accountId、authorities、过期时间
- 返回 LoginVO (token, role, accountId, username)

### 1.3 鉴权（每次请求）

- JwtAuthenticationFilter 从 Authorization header 提取 Bearer token
- 验证签名 → 检查 Redis 黑名单 → 设置 SecurityContext
- 后续通过 @PreAuthornize 注解控制接口权限

### 1.4 登出

- POST /auth/logout → SecurityConfig 的 logout handler 自动调用
- 提取 token 的 jti → 写入 Redis 黑名单，TTL = token 剩余有效期
- 该 token 后续请求均返回 401

### 1.5 无认证访问

- /auth/login、/auth/register → 公开
- 其余所有接口需带有效 token
- 无 token / 已登出 → 401
- 有 token 但权限不足 → 403

---

## 二、用户管理

### 2.1 教师管理 (Teacher)

| 操作   | 权限    | 说明                       |
|------|-------|--------------------------|
| 创建教师 | ADMIN | 工号唯一，account_id 可选       |
| 编辑教师 | ADMIN |                          |
| 删除教师 | ADMIN |                          |
| 查询教师 | 认证用户  | 分页+详情                    |
| 绑定账号 | ADMIN | 给已有教师 profile 关联 account |
| 解绑账号 | ADMIN | 解除关联，保留 profile          |

### 2.2 学生管理 (Student)

| 操作    | 权限            | 说明                            |
|-------|---------------|-------------------------------|
| 创建学生  | ADMIN/TEACHER | 学号唯一，account_id 可选，可选 clazzId |
| 编辑学生  | ADMIN/TEACHER |                               |
| 删除学生  | ADMIN/TEACHER |                               |
| 查询学生  | 认证用户          | 分页，可按班级筛选                     |
| 绑定/解绑 | ADMIN/TEACHER |                               |

### 2.3 管理员管理 (Admin)

| 操作   | 权限    | 说明          |
|------|-------|-------------|
| CRUD | ADMIN | 仅 ADMIN 可操作 |

### 2.4 账号管理 (Account)

| 操作    | 权限    | 说明      |
|-------|-------|---------|
| 修改密码  | 本人    | 需验证原密码  |
| 启用/禁用 | ADMIN | 禁用后无法登录 |

---

## 三、课程与知识点

### 3.1 课程管理 (Course)

| 操作       | 权限    | 说明           |
|----------|-------|--------------|
| 创建/编辑/删除 | ADMIN |              |
| 查询       | 认证用户  | 分页           |
| 分配教师     | ADMIN | 课程-教师 M:N 关联 |
| 移除教师     | ADMIN |              |
| 查看课程教师   | 认证用户  |              |

### 3.2 知识点管理 (KnowledgePoint)

| 操作   | 权限            | 说明            |
|------|---------------|---------------|
| CRUD | TEACHER/ADMIN |               |
| 关联课程 | TEACHER/ADMIN | 知识点-课程 M:N 关联 |

---

## 四、题库管理

### 4.1 题型支持

| 题型  | 表                     | 客观题 | 特点                         |
|-----|-----------------------|-----|----------------------------|
| 选择题 | choice_question       | 是   | options JSON 格式，支持 2-N 个选项 |
| 判断题 | true_false_question   | 是   | true/false                 |
| 填空题 | fill_blank_question   | 半客观 | 多空位，答案 JSON 数组             |
| 简答题 | short_answer_question | 否   | 可选子问题数、参考关键词、评分标准          |

### 4.2 通用操作

- 创建题目：写入题目 + 知识点关联（M:N）
- 编辑题目：更新题目 + 同步知识点关联
- **软删除**：标记 deleted=1，数据保留
- 分页筛选：可按难度、关键词过滤
- 批量删除

### 4.3 知识点关联

- 每道题可关联多个知识点（通过 xxx_question_kp 表）
- 创建/编辑时一并维护关联关系

---

## 五、考试管理

### 5.1 考试 (Exam) 生命周期

```
DRAFT → PUBLISHED → IN_PROGRESS → FINISHED
```

| 状态          | 可操作        | 说明          |
|-------------|------------|-------------|
| DRAFT       | 编辑、删除、添加试卷 | 草稿阶段        |
| PUBLISHED   | 查看         | 已发布，等待开始时间  |
| IN_PROGRESS | 查看         | 考试进行中，学生可作答 |
| FINISHED    | 查看         | 已结束，不再接受作答  |

### 5.2 创建考试

- 设置标题、说明、开始时间、结束时间、时长(分钟)
- 指定课程 + 班级
- 初始状态 = DRAFT

### 5.3 试卷 (ExamPaper) 管理

一张考试可以有多张试卷（多试卷池）

**题型框架 (Section):**

- 每种题型定义一个 Section：类型、标题、题目数量、每题分值、排序
- 例如："一、选择题（每题2分，共20题）"

| 操作   | 说明                  |
|------|---------------------|
| 添加试卷 | 附带 sections 定义      |
| 编辑试卷 | 删除旧 sections + 重建   |
| 删除试卷 | 级联删除 sections 和快照题目 |

### 5.4 发布考试 (核心逻辑)

`POST /exams/{id}/publish` 触发：

1. 校验状态 = DRAFT
2. 遍历每张试卷的每个 Section
3. 根据 `section.type` 从题库中**随机抽取** `section.count` 道题
4. 将抽取的题目**快照**到 `exam_paper_xxx_question` 表
    - 复制 stem、options、answer、analysis 等全部字段
    - 保存 source_question_id 指向原题（可追溯）
    - **与原题库解耦**：后续修改原题不影响已发布考试
5. 汇总计算 `paper.total_score`
6. 查询考试班级的所有学生
7. 为每个学生创建 Submission（状态 ANSWERING，分配试卷）
8. 更新 exam.status = PUBLISHED

---

## 六、学生作答

### 6.1 开始考试

`POST /exam-taking/{examId}/start`

- 校验考试状态（PUBLISHED 或 IN_PROGRESS）
- 返回已分配的 submission 信息

### 6.2 获取试卷

`GET /exam-taking/submissions/{submissionId}/paper`

- 返回完整的试卷结构（sections + 快照题目）
- **不含正确答案**，仅题目内容
- 包含每题的分值和排序

### 6.3 保存答案

`POST /exam-taking/submissions/{submissionId}/answer`

- 支持逐题保存/覆盖（questionType + questionId + content）
- 仅 ANSWERING 状态可操作
- 记录 answeredAt 时间戳（答题轨迹）

### 6.4 交卷

`POST /exam-taking/submissions/{submissionId}/submit`

- 状态 ANSWERING → SUBMITTED
- 记录 submitTime
- 触发自动评分

---

## 七、评分系统

### 7.1 自动评分（交卷时同步触发）

| 题型  | 评分方式                            |
|-----|---------------------------------|
| 选择题 | content == snapshot.answer → 得分 |
| 判断题 | content == snapshot.answer → 得分 |
| 填空题 | 后续可扩展精确匹配/模糊匹配                  |

- 客观题得分写入 answer.score
- 汇总到 submission.total_score
- 全客观题 → status = GRADED
- 有主观题 → status = SUBMITTED（等待人工阅卷）
- 错题自动收录到 wrong_book

### 7.2 人工阅卷

| 操作     | 说明                        |
|--------|---------------------------|
| 查看待阅列表 | 按 exam 筛选 SUBMITTED 状态的答卷 |
| 查看学生作答 | 返回填空题 + 简答题的作答详情          |
| 单题评分   | 教师填入 score，记录 scored_by   |
| 完成阅卷   | 汇总总分（客观 + 主观），状态 → GRADED |

---

## 八、错题本（Phase 2）

| 功能    | 说明                   |
|-------|----------------------|
| 自动收录  | 评分后得分为 0 的题目自动加入错题本  |
| 重复计数  | 同题多次答错累加 wrong_count |
| 分页查询  | 按学生分页查询错题            |
| 标记已复习 | reviewed=true，记录复习状态 |

---

## 九、监考日志（Phase 2）

| 功能       | 说明                       |
|----------|--------------------------|
| 记录切屏     | type=TAB_SWITCH          |
| 记录 IP 变更 | type=IP_MISMATCH         |
| 查询       | 按 submission / exam 维度查询 |

---

## 十、组卷规则（Phase 2）

`exam_rule` 表存储 JSON 格式的组卷规则配置：

- 难度分布比例
- 知识点覆盖要求
- 题型分值约束
- 发布时替代随机抽题，按规则智能选题

---

## 十一、接口权限汇总

| 角色      | 权限范围                 |
|---------|----------------------|
| ADMIN   | 所有接口，含用户管理、课程管理、系统配置 |
| TEACHER | 题库管理、考试管理、阅卷、学生管理    |
| STUDENT | 查看课程、查看试卷、参加考试、查看成绩  |

---

## 十二、技术要点

- **不用 formLogin**：登录由 AuthController JSON 接口处理
- **不用 Session**：STATELESS，纯 JWT 认证
- **JWT 黑名单**：Redis 存储已登出 token 的 jti，TTL 自动过期
- **快照解耦**：发布考试时复制题目数据，后续原题修改不影响已发布考试
- **软删除**：题库题目标记 deleted=1，MyBatis-Plus 逻辑删除自动过滤
- **级联删除**：ExamPaper → Section → 快照题目（ON DELETE CASCADE）
- **事务保护**：发布考试、交卷评分等关键操作加 @Transactional
- **状态机**：考试状态严格单向流转，不允许回退
