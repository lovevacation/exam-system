# Phase 2 — 题库与考试核心业务

## 权限模块收尾（已完成）

- [x] SecurityConfig 路径对齐
- [x] AccountVo 删掉 password 字段

---

## 1. 题库管理（已完成）

- [x] KnowledgePoint — CRUD
- [x] ChoiceQuestion — CRUD + M:N 知识点关联 + JSON options + 软删除
- [x] TrueFalseQuestion — CRUD + M:N 知识点关联 + 软删除
- [x] FillBlankQuestion — CRUD + M:N 知识点关联 + JSON answer + 软删除
- [x] ShortAnswerQuestion — CRUD + M:N 知识点关联 + JSON keywords + 软删除

API 端点:
GET/POST /api/knowledge-points
GET/PUT/DELETE /api/knowledge-points/{id}
GET/POST /api/questions/choice
GET/PUT/DELETE /api/questions/choice/{id}
GET/POST /api/questions/true-false
GET/PUT/DELETE /api/questions/true-false/{id}
GET/POST /api/questions/fill-blank
GET/PUT/DELETE /api/questions/fill-blank/{id}
GET/POST /api/questions/short-answer
GET/PUT/DELETE /api/questions/short-answer/{id}

---

## 2. 组卷（你来做 — 核心难点，练快照模式 + 事务）

### 2.1 创建试卷框架

- [ ] POST /api/exam-papers — 创建 ExamPaper + 多个 ExamPaperSection
- [ ] Section 包含：题型类型、标题、题数、每题分值

### 2.2 选题入库（快照模式）

- [ ] POST /api/exam-papers/{id}/sections/{sectionId}/questions
- [ ] 从题库复制到快照表（题干/选项/答案/解析/分值/知识点全量快照）
- [ ] 记录 source_question_id 用于追溯
- [ ] 更新 ExamPaper.total_score

### 2.3 发布考试

- [ ] POST /api/exams/{id}/publish — status DRAFT to PUBLISHED

---

## 3. 考试作答（你来做 — 状态机 + 策略模式）

### 3.1 开始考试

- [ ] POST /api/exams/{examId}/start — 创建 Submission
- [ ] 随机分配一张 ExamPaper
- [ ] status = ANSWERING

### 3.2 提交答案

- [ ] 四种题型各自保存接口

### 3.3 交卷

- [ ] POST /api/submissions/{id}/submit — status to SUBMITTED
- [ ] 自动评分：选择/判断直接比对，填空关键词匹配

---

## 4. 成绩查看（你来做）

- [ ] GET /api/exams/{id}/results — 教师查看全班成绩
- [ ] GET /api/submissions/{id} — 学生查看自己的答卷
