## 实体设计

### 用户与权限

- **Account** — 账号（用户名、手机号、邮箱、密码、role 枚举：SYSTEM_ADMIN / INSTITUTION_ADMIN / TUTOR / LEARNER。只负责登录认证，身份靠
  role 区分）
- **Institution** — 机构/组织（名称、描述。教师和学生都归属于一个机构）
- **TutorProfile** — 导师/教师的个人档案（工号、姓名、职称、履历、擅长领域、account_id、institution_id）
- **LearnerProfile** — 学习者/学生的个人档案（学号、姓名、年级、专业、积分、account_id、institution_id）
- **AdminProfile** — 管理员的个人档案（管理员号、姓名、account_id）

> 三个 Profile 表是"简历/resume"，Account 表是"身份"。一个人只有一个 Account，根据 role 拥有对应类型的 Profile。题目和试卷的
> institution_id 是冗余字段，创建时从 Profile 复制。

### 课程与班级

- **Course** — 课程（名称。教师 M:N 通过 course_tutor_rel；学生 M:N 通过 course_learner_rel）
- **CourseTutor** — 课程-教师关联表（course_id + tutor_id）
- **CourseLearnerRel** — 课程-学生关联表（course_id + learner_id）
- **Clazz** — 班级（名称。学生和班级是 M:N，通过 `learner_clazz_rel` 关联）
- **LearnerClazzRel** — 学生-班级关联表（learner_id + clazz_id）

### 题库（按题型分表）

- **KnowledgePoint** — 知识点（与 Course 是 M:N，通过 `course_knowledge_point_rel` 关联；与四种题型也是 M:N，通过各自的关联表）
- **CourseKnowledgePoint** — 课程-知识点关联表（course_id + kp_id）
- **ChoiceQuestionKP** — 选择题-知识点关联表（choice_question_id + kp_id）
- **TrueFalseQuestionKP** — 判断题-知识点关联表（true_false_question_id + kp_id）
- **FillBlankQuestionKP** — 填空题-知识点关联表（fill_blank_question_id + kp_id）
- **ShortAnswerQuestionKP** — 简答题-知识点关联表（short_answer_question_id + kp_id）
- **ChoiceQuestion** — 选择题（题干、选项 JSON（id+text）、选项数、正确答案（存 option_id）、难度、分值、解析）
- **TrueFalseQuestion** — 判断题（题干、正确答案 true/false、难度、分值、解析）
- **FillBlankQuestion** — 填空题（题干、空位数、空位答案 JSON、难度、分值、解析）
- **ShortAnswerQuestion** — 简答题（题干、子问题数、参考关键词 JSON、评分标准、难度、分值、解析）

> **为什么知识点和题目是 M:N？**  
> 一道题完全可能涉及多个知识点。比如数学题"求 f(x)=x² 在 x=1 处的导数"，既考查"导数定义"又考查"导数运算"。1:N
> 会让教师出题时只能选一个"主要"知识点，丢失信息。M:N 让标签更准确，成绩分析时按知识点统计也更真实。

### 考试

- **Exam** — 考试（关联课程，参加者为课程内所有学生，通过 course_learner_rel 确定）
- **ExamPaper** — 试卷（名称、总分。Exam 1:N ExamPaper，支持多试卷池，学生随机分配不同试卷防作弊）
- **ExamPaperSection** — 题型框架（弱实体，属于 ExamPaper。规定题型、题数、每题分值）
- **ExamPaperChoiceQuestion** — 选择题快照（发布时从 ChoiceQuestion 复制，保留 source_question_id 追溯）
- **ExamPaperTrueFalseQuestion** — 判断题快照
- **ExamPaperFillBlankQuestion** — 填空题快照
- **ExamPaperShortAnswerQuestion** — 简答题快照
- **ExamRule** — 组卷规则（Phase 2，题型分布/难度比例/知识点覆盖）

> **多试卷池模式**  
> Exam 1:N
> ExamPaper。教师可为一场考试创建多张等效试卷（难度、知识点覆盖一致），学生开始考试时系统随机分配一张。邻座学生拿到不同试卷，从源头防止抄袭。  
> **Phase 1 实现单卷**：教师只创建一张试卷，所有学生共用（退化为统一试卷模式，适合小测/作业）。  
> **Phase 2 实现多卷**：支持批量生成等效试卷 + 随机分配策略。Submission 通过 `exam_paper_id` 记录每个学生拿到的试卷。

### 作答与评分（按题型分表）

- **Submission** — 答卷（关联 Exam + ExamPaper + LearnerProfile，记录学生被分配到的试卷，状态：作答中/已交卷/已评分，交卷时间，总分）
- **ChoiceAnswer** — 选择题作答（关联 Submission + ExamPaperChoiceQuestion，所选选项、得分、时间戳）
- **TrueFalseAnswer** — 判断题作答（关联 Submission + ExamPaperTrueFalseQuestion，true/false、得分、时间戳）
- **FillBlankAnswer** — 填空题作答（关联 Submission + ExamPaperFillBlankQuestion，空位答案 JSON、得分、时间戳）
- **ShortAnswerAnswer** — 简答题作答（关联 Submission + ExamPaperShortAnswerQuestion，文本内容、得分、阅卷教师、时间戳）

### 监考（Phase 2）

- **CheatLog** — 切屏/异常记录（关联 Submission，类型、时间戳）

### 学习帮手（Phase 2，依赖 source_question_id 追溯链路）

- **WrongBook** — 错题本（关联 LearnerProfile + 原题 source_question_id + 题型，记录错误答案、错题次数、复习状态）

---

## 基数关系

### 用户与组织

| 关系                       | 基数  | 外键落在                                    |
|--------------------------|-----|-----------------------------------------|
| Account → TutorProfile   | 1:1 | TutorProfile.account_id                 |
| Account → LearnerProfile | 1:1 | LearnerProfile.account_id               |
| Account → AdminProfile   | 1:1 | AdminProfile.account_id                 |
| TutorProfile → Course    | M:N | CourseTutor (course_id + tutor_id)      |
| LearnerProfile → Clazz   | M:N | LearnerClazzRel (learner_id + clazz_id) |
| TutorProfile → Exam      | 1:N | Exam.creator_id                         |

### 题库

| 关系                                   | 基数  | 外键落在                                                     |
|--------------------------------------|-----|----------------------------------------------------------|
| Course → KnowledgePoint              | M:N | CourseKnowledgePoint (course_id + kp_id)                 |
| KnowledgePoint → ChoiceQuestion      | M:N | ChoiceQuestionKP (choice_question_id + kp_id)            |
| KnowledgePoint → TrueFalseQuestion   | M:N | TrueFalseQuestionKP (true_false_question_id + kp_id)     |
| KnowledgePoint → FillBlankQuestion   | M:N | FillBlankQuestionKP (fill_blank_question_id + kp_id)     |
| KnowledgePoint → ShortAnswerQuestion | M:N | ShortAnswerQuestionKP (short_answer_question_id + kp_id) |

### 考试

| 关系                                              | 基数  | 外键落在                                      | 说明                    |
|-------------------------------------------------|-----|-------------------------------------------|-----------------------|
| Exam → Course                                   | N:1 | Exam.course_id                            |                       |
| Course → LearnerProfile                         | M:N | CourseLearnerRel (course_id + learner_id) |                       |
| Exam → TutorProfile                             | N:1 | Exam.creator_id                           | 创建者                   |
| Exam → ExamPaper                                | 1:N | ExamPaper.exam_id                         | 多试卷池，学生随机分配           |
| ExamPaper → ExamPaperSection                    | 1:N | ExamPaperSection.exam_paper_id            | 弱实体，ON DELETE CASCADE |
| ExamPaperSection → ExamPaperChoiceQuestion      | 1:N | ExamPaperChoiceQuestion.section_id        | type=CHOICE 时         |
| ExamPaperSection → ExamPaperTrueFalseQuestion   | 1:N | ExamPaperTrueFalseQuestion.section_id     | type=TRUE_FALSE 时     |
| ExamPaperSection → ExamPaperFillBlankQuestion   | 1:N | ExamPaperFillBlankQuestion.section_id     | type=FILL_BLANK 时     |
| ExamPaperSection → ExamPaperShortAnswerQuestion | 1:N | ExamPaperShortAnswerQuestion.section_id   | type=SHORT_ANSWER 时   |

### 作答

| 关系                                               | 基数  | 外键落在                             |
|--------------------------------------------------|-----|----------------------------------|
| Submission → Exam                                | N:1 | Submission.exam_id               |
| Submission → ExamPaper                           | N:1 | Submission.exam_paper_id         |
| Submission → LearnerProfile                      | N:1 | Submission.student_id            |
| ChoiceAnswer → Submission                        | N:1 | ChoiceAnswer.submission_id       |
| ChoiceAnswer → ExamPaperChoiceQuestion           | N:1 | ChoiceAnswer.question_id         |
| TrueFalseAnswer → Submission                     | N:1 | TrueFalseAnswer.submission_id    |
| TrueFalseAnswer → ExamPaperTrueFalseQuestion     | N:1 | TrueFalseAnswer.question_id      |
| FillBlankAnswer → Submission                     | N:1 | FillBlankAnswer.submission_id    |
| FillBlankAnswer → ExamPaperFillBlankQuestion     | N:1 | FillBlankAnswer.question_id      |
| ShortAnswerAnswer → Submission                   | N:1 | ShortAnswerAnswer.submission_id  |
| ShortAnswerAnswer → ExamPaperShortAnswerQuestion | N:1 | ShortAnswerAnswer.question_id    |
| Submission → CheatLog                            | 1:N | CheatLog.submission_id (Phase 2) |

---

## 追溯链路（复习/学习帮手的数据基础）

```
学生查看错题
  ShortAnswerAnswer --question_id--> ExamPaperShortAnswerQuestion --source_question_id--> ShortAnswerQuestion
                                                                  --knowledge_point_ids--> [101, 102] → KnowledgePoint
```

快照虽然与题库解耦，但通过 `source_question_id` 保留了一条追溯链：

| 场景             | 需要的数据          | 数据来源                                                            |
|----------------|----------------|-----------------------------------------------------------------|
| 错题回顾（看原题+解析）   | 题干、选项、答案、解析    | ExamPaperXxxQuestion 快照（自包含，不依赖原题）                              |
| 知识点薄弱分析        | 按知识点统计得分率      | ExamPaperXxxQuestion.knowledge_point_ids (JSON 数组)              |
| 同类题推荐（避开已做过的题） | 同一知识点下未做过的题    | source_question_id → 题库 XxxQuestion → XxxQuestionKP → 查同类题，排除已做 |
| 原题被修改后对比       | 新旧版本差异         | source_question_id 可空，原题存在时才可对比                                 |
| 错题本            | 汇总错题，按知识点/题型分类 | WrongBook + source_question_id 关联                               |

> **source_question_id 为什么不是强制 FK？**  
> 原题可能被教师修改或软删除。如果做成强制外键，删除原题会牵连快照，或者阻止教师清理题库。快照本身已包含完整的题目数据（题干、选项、答案、解析），
`source_question_id` 只是一个"尽力追溯"的软链接——原题还在就能追，原题删了也不影响考试记录的完整性。

---

## 试卷结构示例

```
Exam "期末数学考试"
  ├── ExamPaper "期末数学试卷-A卷"  (学生随机分配)
  │     ├── ExamPaperSection "选择题"  type=CHOICE  count=20  scorePerQ=2
  │     │     ├── ExamPaperChoiceQuestion (快照)  order=1  source_question_id=501  kp_ids=[1,2]
  │     │     └── ...
  │     └── ...
  ├── ExamPaper "期末数学试卷-B卷"
  │     └── ...
  └── ExamPaper "期末数学试卷-C卷"
        └── ...
```

---

## 作答层级示意

```
LearnerProfile "张三"
  └── Submission (exam_id=1, exam_paper_id=10, status=已交卷)
        ├── ChoiceAnswer      (question_id=101, content="1",   score=2, 时间戳=...)
        ├── ChoiceAnswer      (question_id=102, content="2",   score=2, 时间戳=...)
        ├── TrueFalseAnswer   (question_id=201, content=true,  score=1, 时间戳=...)
        ├── FillBlankAnswer   (question_id=301, content='["x²","2x"]', score=3, 时间戳=...)
        └── ShortAnswerAnswer (question_id=401, content="因为导数定义...", score=null, 时间戳=...)
                                                                          ↑ 简答题待阅卷
```

---

## 实体属性定义

> 通用约定：每表必有 `id BIGINT AUTO_INCREMENT PRIMARY KEY`、`created_at DATETIME DEFAULT CURRENT_TIMESTAMP`、
`updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE`，下文不再重复列出这三列。MySQL 实际用 `TINYINT(1)` 表示布尔，文档统一写作
> BOOLEAN 便于阅读。

### 用户与权限

**Account** — 账号（纯登录认证，身份靠 role 区分）

| 字段             | 类型                                                         | 约束                                  | 说明                         |
|----------------|------------------------------------------------------------|-------------------------------------|----------------------------|
| id             | BIGINT                                                     | AUTO_INCREMENT PK                   |                            |
| username       | VARCHAR(50)                                                | UNIQUE NOT NULL                     | 登录用户名                      |
| nickname       | VARCHAR(50)                                                |                                     | 显示昵称                       |
| avatar         | VARCHAR(255)                                               |                                     | 头像 URL                     |
| phone          | VARCHAR(20)                                                | UNIQUE                              | 手机号                        |
| email          | VARCHAR(100)                                               | UNIQUE                              | 邮箱                         |
| password       | VARCHAR(255)                                               | NOT NULL                            | BCrypt 编码                  |
| institution_id | BIGINT                                                     | FK→Institution                      | 所属机构（系统管理员为 null）          |
| role           | ENUM('SYSTEM_ADMIN','INSTITUTION_ADMIN','TUTOR','LEARNER') | NOT NULL                            | 角色                         |
| enabled        | BOOLEAN                                                    | DEFAULT 1                           | 禁用/启用                      |
| jwt_version    | BIGINT                                                     | DEFAULT 0                           | JWT 版本号（封禁/改角色时 +1 强制重新登录） |
| created_at     | DATETIME                                                   | DEFAULT CURRENT_TIMESTAMP           |                            |
| updated_at     | DATETIME                                                   | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                            |

**Institution** — 机构/组织

| 字段          | 类型           | 约束                                  | 说明   |
|-------------|--------------|-------------------------------------|------|
| id          | BIGINT       | AUTO_INCREMENT PK                   |      |
| name        | VARCHAR(100) | NOT NULL                            | 机构名称 |
| description | VARCHAR(500) |                                     | 机构描述 |
| created_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |      |
| updated_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |      |

**TutorProfile** — 教师/导师个人档案

| 字段             | 类型           | 约束                                  | 说明               |
|----------------|--------------|-------------------------------------|------------------|
| id             | BIGINT       | AUTO_INCREMENT PK                   |                  |
| account_id     | BIGINT       | FK→Account UNIQUE NOT NULL          | 1:1 账号           |
| institution_id | BIGINT       | FK→Institution                      | 所属机构             |
| teacher_no     | VARCHAR(30)  | UNIQUE NOT NULL                     | 工号               |
| name           | VARCHAR(50)  | NOT NULL                            | 姓名               |
| avatar         | VARCHAR(255) |                                     | 头像 URL           |
| title          | VARCHAR(100) |                                     | 头衔（如"高级工程师"）     |
| bio            | TEXT         |                                     | 个人简介             |
| subjects       | JSON         |                                     | 擅长领域 ["数学","算法"] |
| email          | VARCHAR(100) |                                     | 联系邮箱             |
| phone          | VARCHAR(20)  |                                     | 联系电话             |
| website        | VARCHAR(255) |                                     | 个人网站/博客          |
| github         | VARCHAR(100) |                                     | GitHub 用户名       |
| question_count | INT          | DEFAULT 0                           | 贡献题目数（冗余）        |
| created_at     | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |                  |
| updated_at     | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                  |

**LearnerProfile** — 学习者/学生个人档案

| 字段             | 类型           | 约束                                  | 说明         |
|----------------|--------------|-------------------------------------|------------|
| id             | BIGINT       | AUTO_INCREMENT PK                   |            |
| account_id     | BIGINT       | FK→Account UNIQUE NOT NULL          | 1:1 账号     |
| institution_id | BIGINT       | FK→Institution                      | 所属机构       |
| student_no     | VARCHAR(30)  | UNIQUE NOT NULL                     | 学号         |
| name           | VARCHAR(50)  | NOT NULL                            | 姓名         |
| nickname       | VARCHAR(50)  |                                     | 显示昵称       |
| avatar         | VARCHAR(255) |                                     | 头像 URL     |
| bio            | TEXT         |                                     | 个人简介       |
| grade          | VARCHAR(50)  |                                     | 年级         |
| major          | VARCHAR(100) |                                     | 专业         |
| github         | VARCHAR(100) |                                     | GitHub 用户名 |
| email          | VARCHAR(100) |                                     | 联系邮箱       |
| phone          | VARCHAR(20)  |                                     | 联系电话       |
| clazz_id       | BIGINT       | FK→Clazz                            | 所属班级       |
| points         | INT          | DEFAULT 0                           | 积分         |
| question_count | INT          | DEFAULT 0                           | 贡献题目数      |
| created_at     | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |            |
| updated_at     | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |            |

**AdminProfile** — 管理员个人档案

| 字段         | 类型           | 约束                                  | 说明     |
|------------|--------------|-------------------------------------|--------|
| id         | BIGINT       | AUTO_INCREMENT PK                   |        |
| account_id | BIGINT       | FK→Account UNIQUE NOT NULL          | 1:1 账号 |
| admin_no   | VARCHAR(30)  | UNIQUE NOT NULL                     | 管理员号   |
| name       | VARCHAR(50)  | NOT NULL                            | 姓名     |
| avatar     | VARCHAR(255) |                                     | 头像 URL |
| email      | VARCHAR(100) |                                     | 联系邮箱   |
| phone      | VARCHAR(20)  |                                     | 联系电话   |
| created_at | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |        |
| updated_at | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |        |

---

### 课程与班级

**Course** — 课程

| 字段          | 类型           | 约束                                  | 说明   |
|-------------|--------------|-------------------------------------|------|
| id          | BIGINT       | AUTO_INCREMENT PK                   |      |
| name        | VARCHAR(100) | NOT NULL                            | 课程名称 |
| description | VARCHAR(500) |                                     | 课程描述 |
| created_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |      |
| updated_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |      |

**CourseTeacher** — 课程-教师关联（M:N）

| 字段         | 类型       | 约束                            | 说明   |
|------------|----------|-------------------------------|------|
| id         | BIGINT   | AUTO_INCREMENT PK             |      |
| course_id  | BIGINT   | FK→Course NOT NULL            |      |
| teacher_id | BIGINT   | FK→Teacher NOT NULL           |      |
|            |          | UNIQUE(course_id, teacher_id) | 联合唯一 |
| created_at | DATETIME | DEFAULT CURRENT_TIMESTAMP     |      |

**Clazz** — 班级

| 字段         | 类型           | 约束                                  | 说明          |
|------------|--------------|-------------------------------------|-------------|
| id         | BIGINT       | AUTO_INCREMENT PK                   |             |
| name       | VARCHAR(100) | NOT NULL                            | 班级名称        |
| grade      | VARCHAR(50)  |                                     | 年级（如 2024级） |
| created_at | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |             |
| updated_at | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |             |

---

### 题库

**KnowledgePoint** — 知识点

| 字段          | 类型           | 约束                                  | 说明    |
|-------------|--------------|-------------------------------------|-------|
| id          | BIGINT       | AUTO_INCREMENT PK                   |       |
| name        | VARCHAR(200) | NOT NULL                            | 知识点名称 |
| description | VARCHAR(500) |                                     | 描述    |
| created_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |       |
| updated_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |       |

**CourseKnowledgePoint** — 课程-知识点关联（M:N）

| 字段                 | 类型       | 约束                         | 说明   |
|--------------------|----------|----------------------------|------|
| id                 | BIGINT   | AUTO_INCREMENT PK          |      |
| course_id          | BIGINT   | FK→Course NOT NULL         |      |
| knowledge_point_id | BIGINT   | FK→KnowledgePoint NOT NULL |      |
|                    |          | UNIQUE(course_id, kp_id)   | 联合唯一 |
| created_at         | DATETIME | DEFAULT CURRENT_TIMESTAMP  |      |

**ChoiceQuestionKP** — 选择题-知识点关联（M:N）

| 字段                 | 类型       | 约束                                | 说明   |
|--------------------|----------|-----------------------------------|------|
| id                 | BIGINT   | AUTO_INCREMENT PK                 |      |
| choice_question_id | BIGINT   | FK→ChoiceQuestion NOT NULL        |      |
| knowledge_point_id | BIGINT   | FK→KnowledgePoint NOT NULL        |      |
|                    |          | UNIQUE(choice_question_id, kp_id) | 联合唯一 |
| created_at         | DATETIME | DEFAULT CURRENT_TIMESTAMP         |      |

**TrueFalseQuestionKP** — 判断题-知识点关联（M:N）

| 字段                     | 类型       | 约束                                    | 说明   |
|------------------------|----------|---------------------------------------|------|
| id                     | BIGINT   | AUTO_INCREMENT PK                     |      |
| true_false_question_id | BIGINT   | FK→TrueFalseQuestion NOT NULL         |      |
| knowledge_point_id     | BIGINT   | FK→KnowledgePoint NOT NULL            |      |
|                        |          | UNIQUE(true_false_question_id, kp_id) | 联合唯一 |
| created_at             | DATETIME | DEFAULT CURRENT_TIMESTAMP             |      |

**FillBlankQuestionKP** — 填空题-知识点关联（M:N）

| 字段                     | 类型       | 约束                                    | 说明   |
|------------------------|----------|---------------------------------------|------|
| id                     | BIGINT   | AUTO_INCREMENT PK                     |      |
| fill_blank_question_id | BIGINT   | FK→FillBlankQuestion NOT NULL         |      |
| knowledge_point_id     | BIGINT   | FK→KnowledgePoint NOT NULL            |      |
|                        |          | UNIQUE(fill_blank_question_id, kp_id) | 联合唯一 |
| created_at             | DATETIME | DEFAULT CURRENT_TIMESTAMP             |      |

**ShortAnswerQuestionKP** — 简答题-知识点关联（M:N）

| 字段                       | 类型       | 约束                                      | 说明   |
|--------------------------|----------|-----------------------------------------|------|
| id                       | BIGINT   | AUTO_INCREMENT PK                       |      |
| short_answer_question_id | BIGINT   | FK→ShortAnswerQuestion NOT NULL         |      |
| knowledge_point_id       | BIGINT   | FK→KnowledgePoint NOT NULL              |      |
|                          |          | UNIQUE(short_answer_question_id, kp_id) | 联合唯一 |
| created_at               | DATETIME | DEFAULT CURRENT_TIMESTAMP               |      |

**ChoiceQuestion** — 选择题

| 字段           | 类型          | 约束                                  | 说明                                                        |
|--------------|-------------|-------------------------------------|-----------------------------------------------------------|
| id           | BIGINT      | AUTO_INCREMENT PK                   |                                                           |
| stem         | TEXT        | NOT NULL                            | 题干                                                        |
| options      | JSON        | NOT NULL                            | `[{"id":1,"text":"选项A"},...]`，id 题内唯一从 1 递增，label 由前端按序生成 |
| option_count | TINYINT     | NOT NULL                            | 选项数目（冗余，方便前端渲染和校验）                                        |
| answer       | VARCHAR(10) | NOT NULL                            | 正确答案，存 option_id 如 `"1"`                                  |
| difficulty   | TINYINT     | DEFAULT 1                           | 1-简单 2-中等 3-困难                                            |
| score        | INT         | DEFAULT 0                           | 建议分值                                                      |
| analysis     | TEXT        |                                     | 题目解析                                                      |
| teacher_id   | BIGINT      | FK→Teacher NOT NULL                 | 创建者                                                       |
| is_deleted   | BOOLEAN     | DEFAULT 0                           | 软删除                                                       |
| created_at   | DATETIME    | DEFAULT CURRENT_TIMESTAMP           |                                                           |
| updated_at   | DATETIME    | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                                                           |

**TrueFalseQuestion** — 判断题

| 字段         | 类型       | 约束                                  | 说明                  |
|------------|----------|-------------------------------------|---------------------|
| id         | BIGINT   | AUTO_INCREMENT PK                   |                     |
| stem       | TEXT     | NOT NULL                            | 题干                  |
| answer     | BOOLEAN  | NOT NULL                            | 正确答案 1=true 0=false |
| difficulty | TINYINT  | DEFAULT 1                           |                     |
| score      | INT      | DEFAULT 0                           |                     |
| analysis   | TEXT     |                                     |                     |
| teacher_id | BIGINT   | FK→Teacher NOT NULL                 |                     |
| is_deleted | BOOLEAN  | DEFAULT 0                           |                     |
| created_at | DATETIME | DEFAULT CURRENT_TIMESTAMP           |                     |
| updated_at | DATETIME | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                     |

**FillBlankQuestion** — 填空题

| 字段          | 类型       | 约束                                  | 说明                                                 |
|-------------|----------|-------------------------------------|----------------------------------------------------|
| id          | BIGINT   | AUTO_INCREMENT PK                   |                                                    |
| stem        | TEXT     | NOT NULL                            | 题干（用 `___` 或 `{blank}` 标记空位）                       |
| blank_count | TINYINT  | NOT NULL                            | 空位数量                                               |
| answer      | JSON     | NOT NULL                            | 正确答案，如 `["关键词1","关键词2"]`，按空位顺序，数组长度应等于 blank_count |
| difficulty  | TINYINT  | DEFAULT 1                           |                                                    |
| score       | INT      | DEFAULT 0                           |                                                    |
| analysis    | TEXT     |                                     |                                                    |
| teacher_id  | BIGINT   | FK→Teacher NOT NULL                 |                                                    |
| is_deleted  | BOOLEAN  | DEFAULT 0                           |                                                    |
| created_at  | DATETIME | DEFAULT CURRENT_TIMESTAMP           |                                                    |
| updated_at  | DATETIME | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                                                    |

**ShortAnswerQuestion** — 简答题

| 字段                 | 类型       | 约束                                  | 说明                               |
|--------------------|----------|-------------------------------------|----------------------------------|
| id                 | BIGINT   | AUTO_INCREMENT PK                   |                                  |
| stem               | TEXT     | NOT NULL                            | 题干                               |
| sub_question_count | TINYINT  | DEFAULT 1                           | 子问题数（一道简答题可含多小问，如"(1)...(2)..."） |
| reference_keywords | JSON     |                                     | 参考关键词 `["关键词1","关键词2"]`，教师阅卷参考   |
| scoring_criteria   | TEXT     |                                     | 评分标准/参考答案                        |
| difficulty         | TINYINT  | DEFAULT 1                           |                                  |
| score              | INT      | DEFAULT 0                           |                                  |
| analysis           | TEXT     |                                     |                                  |
| teacher_id         | BIGINT   | FK→Teacher NOT NULL                 |                                  |
| is_deleted         | BOOLEAN  | DEFAULT 0                           |                                  |
| created_at         | DATETIME | DEFAULT CURRENT_TIMESTAMP           |                                  |
| updated_at         | DATETIME | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                                  |

---

### 考试

**Exam** — 考试

| 字段          | 类型                                                 | 约束                                  | 说明                   |
|-------------|----------------------------------------------------|-------------------------------------|----------------------|
| id          | BIGINT                                             | AUTO_INCREMENT PK                   |                      |
| title       | VARCHAR(200)                                       | NOT NULL                            | 考试名称                 |
| description | TEXT                                               |                                     | 考试说明/注意事项            |
| start_time  | DATETIME                                           | NOT NULL                            | 考试开始时间               |
| end_time    | DATETIME                                           | NOT NULL                            | 考试结束时间               |
| duration    | INT                                                | NOT NULL                            | 考试时长（分钟），冗余字段方便前端倒计时 |
| status      | ENUM('DRAFT','PUBLISHED','IN_PROGRESS','FINISHED') | DEFAULT 'DRAFT'                     |                      |
| course_id   | BIGINT                                             | FK→Course NOT NULL                  | 所属课程                 |
| teacher_id  | BIGINT                                             | FK→Teacher NOT NULL                 | 创建教师                 |
| created_at  | DATETIME                                           | DEFAULT CURRENT_TIMESTAMP           |                      |
| updated_at  | DATETIME                                           | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                      |

**ExamPaper** — 试卷

| 字段          | 类型           | 约束                                  | 说明                 |
|-------------|--------------|-------------------------------------|--------------------|
| id          | BIGINT       | AUTO_INCREMENT PK                   |                    |
| exam_id     | BIGINT       | FK→Exam NOT NULL                    | 所属考试（多张试卷可属同一考试）   |
| name        | VARCHAR(200) | NOT NULL                            | 试卷名称               |
| total_score | INT          | DEFAULT 0                           | 总分（由 Section 汇总计算） |
| created_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP           |                    |
| updated_at  | DATETIME     | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                    |

**ExamPaperSection** — 题型框架（弱实体，属于 ExamPaper）

| 字段                 | 类型                                                      | 约束                        | 说明                   |
|--------------------|---------------------------------------------------------|---------------------------|----------------------|
| id                 | BIGINT                                                  | AUTO_INCREMENT PK         |                      |
| exam_paper_id      | BIGINT                                                  | FK→ExamPaper NOT NULL     | 所属试卷                 |
| type               | ENUM('CHOICE','TRUE_FALSE','FILL_BLANK','SHORT_ANSWER') | NOT NULL                  | 题型                   |
| title              | VARCHAR(100)                                            | NOT NULL                  | 如 "一、选择题（每题2分，共20题）" |
| count              | INT                                                     | NOT NULL                  | 该题型题目数量              |
| score_per_question | INT                                                     | NOT NULL                  | 该题型每题分值              |
| sort_order         | INT                                                     | DEFAULT 0                 | 排序                   |
| created_at         | DATETIME                                                | DEFAULT CURRENT_TIMESTAMP |                      |

**ExamPaperChoiceQuestion** — 选择题快照

| 字段                  | 类型          | 约束                           | 说明                                               |
|---------------------|-------------|------------------------------|--------------------------------------------------|
| id                  | BIGINT      | AUTO_INCREMENT PK            |                                                  |
| section_id          | BIGINT      | FK→ExamPaperSection NOT NULL | 所属题型框架                                           |
| source_question_id  | BIGINT      | 可空，无 FK 约束                   | 原题库题目 ID（追溯/错题本/同类题推荐；原题删除后置 NULL，快照数据不受影响）      |
| stem                | TEXT        | NOT NULL                     | 题干快照                                             |
| options             | JSON        | NOT NULL                     | 选项快照 `[{"id":1,"text":"..."},...]`，id 题内唯一从 1 递增 |
| option_count        | TINYINT     | NOT NULL                     | 选项数目快照                                           |
| answer              | VARCHAR(10) | NOT NULL                     | 正确答案快照（存 option_id）                              |
| analysis            | TEXT        |                              | 解析快照                                             |
| score               | INT         | NOT NULL                     | 实际分值                                             |
| knowledge_point_ids | JSON        |                              | 知识点 ID 数组快照 `[1, 2]`（成绩分析按知识点统计用）                |
| sort_order          | INT         | DEFAULT 0                    | Section 内排序                                      |
| created_at          | DATETIME    | DEFAULT CURRENT_TIMESTAMP    |                                                  |

**ExamPaperTrueFalseQuestion** — 判断题快照

| 字段                  | 类型       | 约束                           | 说明          |
|---------------------|----------|------------------------------|-------------|
| id                  | BIGINT   | AUTO_INCREMENT PK            |             |
| section_id          | BIGINT   | FK→ExamPaperSection NOT NULL |             |
| source_question_id  | BIGINT   | 可空，无 FK 约束                   |             |
| stem                | TEXT     | NOT NULL                     | 题干快照        |
| answer              | BOOLEAN  | NOT NULL                     | 正确答案快照      |
| analysis            | TEXT     |                              | 解析快照        |
| score               | INT      | NOT NULL                     |             |
| knowledge_point_ids | JSON     |                              | 知识点 ID 数组快照 |
| sort_order          | INT      | DEFAULT 0                    |             |
| created_at          | DATETIME | DEFAULT CURRENT_TIMESTAMP    |             |

**ExamPaperFillBlankQuestion** — 填空题快照

| 字段                  | 类型       | 约束                           | 说明                     |
|---------------------|----------|------------------------------|------------------------|
| id                  | BIGINT   | AUTO_INCREMENT PK            |                        |
| section_id          | BIGINT   | FK→ExamPaperSection NOT NULL |                        |
| source_question_id  | BIGINT   | 可空，无 FK 约束                   |                        |
| stem                | TEXT     | NOT NULL                     | 题干快照                   |
| blank_count         | TINYINT  | NOT NULL                     | 空位数快照                  |
| answer              | JSON     | NOT NULL                     | 正确答案快照 `["答案1","答案2"]` |
| analysis            | TEXT     |                              | 解析快照                   |
| score               | INT      | NOT NULL                     |                        |
| knowledge_point_ids | JSON     |                              | 知识点 ID 数组快照            |
| sort_order          | INT      | DEFAULT 0                    |                        |
| created_at          | DATETIME | DEFAULT CURRENT_TIMESTAMP    |                        |

**ExamPaperShortAnswerQuestion** — 简答题快照

| 字段                  | 类型       | 约束                           | 说明          |
|---------------------|----------|------------------------------|-------------|
| id                  | BIGINT   | AUTO_INCREMENT PK            |             |
| section_id          | BIGINT   | FK→ExamPaperSection NOT NULL |             |
| source_question_id  | BIGINT   | 可空，无 FK 约束                   |             |
| stem                | TEXT     | NOT NULL                     | 题干快照        |
| sub_question_count  | TINYINT  | DEFAULT 1                    | 子问题数快照      |
| reference_keywords  | JSON     |                              | 参考关键词快照     |
| scoring_criteria    | TEXT     |                              | 评分标准快照      |
| analysis            | TEXT     |                              | 解析快照        |
| score               | INT      | NOT NULL                     |             |
| knowledge_point_ids | JSON     |                              | 知识点 ID 数组快照 |
| sort_order          | INT      | DEFAULT 0                    |             |
| created_at          | DATETIME | DEFAULT CURRENT_TIMESTAMP    |             |

---

### 作答与评分

**Submission** — 答卷

| 字段            | 类型                                     | 约束                                  | 说明                |
|---------------|----------------------------------------|-------------------------------------|-------------------|
| id            | BIGINT                                 | AUTO_INCREMENT PK                   |                   |
| exam_id       | BIGINT                                 | FK→Exam NOT NULL                    | 所属考试              |
| exam_paper_id | BIGINT                                 | FK→ExamPaper NOT NULL               | 学生被分配到的试卷         |
| student_id    | BIGINT                                 | FK→Student NOT NULL                 | 作答学生              |
| status        | ENUM('ANSWERING','SUBMITTED','GRADED') | DEFAULT 'ANSWERING'                 | 作答中 / 已交卷 / 已评分   |
| total_score   | INT                                    |                                     | 总分（交卷时算客观题，阅卷后更新） |
| submit_time   | DATETIME                               |                                     | 交卷时间              |
|               |                                        | UNIQUE(exam_id, student_id)         | 一人一考一卷            |
| created_at    | DATETIME                               | DEFAULT CURRENT_TIMESTAMP           |                   |
| updated_at    | DATETIME                               | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                   |

**ChoiceAnswer** — 选择题作答

| 字段            | 类型          | 约束                                  | 说明                 |
|---------------|-------------|-------------------------------------|--------------------|
| id            | BIGINT      | AUTO_INCREMENT PK                   |                    |
| submission_id | BIGINT      | FK→Submission NOT NULL              | 所属答卷               |
| question_id   | BIGINT      | FK→ExamPaperChoiceQuestion NOT NULL | 对应快照题目             |
| content       | VARCHAR(10) | NOT NULL                            | 所选选项 id，如 `"1"`    |
| score         | INT         |                                     | 得分（自动评分填入）         |
| scored_by     | BIGINT      | FK→Teacher                          | 始终 NULL（选择由系统自动评分） |
| answered_at   | DATETIME    |                                     | 作答时间戳              |
| created_at    | DATETIME    | DEFAULT CURRENT_TIMESTAMP           |                    |

**TrueFalseAnswer** — 判断题作答

| 字段            | 类型       | 约束                                     | 说明                 |
|---------------|----------|----------------------------------------|--------------------|
| id            | BIGINT   | AUTO_INCREMENT PK                      |                    |
| submission_id | BIGINT   | FK→Submission NOT NULL                 |                    |
| question_id   | BIGINT   | FK→ExamPaperTrueFalseQuestion NOT NULL |                    |
| content       | BOOLEAN  | NOT NULL                               | true / false       |
| score         | INT      |                                        | 得分（自动评分填入）         |
| scored_by     | BIGINT   | FK→Teacher                             | 始终 NULL（判断由系统自动评分） |
| answered_at   | DATETIME |                                        |                    |
| created_at    | DATETIME | DEFAULT CURRENT_TIMESTAMP              |                    |

**FillBlankAnswer** — 填空题作答

| 字段            | 类型       | 约束                                     | 说明                       |
|---------------|----------|----------------------------------------|--------------------------|
| id            | BIGINT   | AUTO_INCREMENT PK                      |                          |
| submission_id | BIGINT   | FK→Submission NOT NULL                 |                          |
| question_id   | BIGINT   | FK→ExamPaperFillBlankQuestion NOT NULL |                          |
| content       | JSON     |                                        | 作答内容 `["填的答案1","填的答案2"]` |
| score         | INT      |                                        | 得分（可自动/可手动，按匹配策略）        |
| scored_by     | BIGINT   | FK→Teacher                             | 自动评分时为 NULL，手动阅卷时填入教师 ID |
| answered_at   | DATETIME |                                        |                          |
| created_at    | DATETIME | DEFAULT CURRENT_TIMESTAMP              |                          |

**ShortAnswerAnswer** — 简答题作答

| 字段            | 类型       | 约束                                       | 说明          |
|---------------|----------|------------------------------------------|-------------|
| id            | BIGINT   | AUTO_INCREMENT PK                        |             |
| submission_id | BIGINT   | FK→Submission NOT NULL                   |             |
| question_id   | BIGINT   | FK→ExamPaperShortAnswerQuestion NOT NULL |             |
| content       | TEXT     |                                          | 学生作答文本      |
| score         | INT      |                                          | 得分（教师阅卷后填入） |
| scored_by     | BIGINT   | FK→Teacher NOT NULL                      | 阅卷教师        |
| answered_at   | DATETIME |                                          |             |
| created_at    | DATETIME | DEFAULT CURRENT_TIMESTAMP                |             |

---

### 监考（Phase 2）

**CheatLog** — 异常行为记录

| 字段            | 类型                               | 约束                        | 说明   |
|---------------|----------------------------------|---------------------------|------|
| id            | BIGINT                           | AUTO_INCREMENT PK         |      |
| submission_id | BIGINT                           | FK→Submission NOT NULL    | 所属答卷 |
| type          | ENUM('TAB_SWITCH','IP_MISMATCH') | NOT NULL                  | 异常类型 |
| detail        | VARCHAR(500)                     |                           | 详情描述 |
| occurred_at   | DATETIME                         | NOT NULL                  | 发生时间 |
| created_at    | DATETIME                         | DEFAULT CURRENT_TIMESTAMP |      |

---

### 学习帮手（Phase 2）

**WrongBook** — 错题本

| 字段                 | 类型                                                      | 约束                                                    | 说明        |
|--------------------|---------------------------------------------------------|-------------------------------------------------------|-----------|
| id                 | BIGINT                                                  | AUTO_INCREMENT PK                                     |           |
| student_id         | BIGINT                                                  | FK→Student NOT NULL                                   | 所属学生      |
| source_question_id | BIGINT                                                  | NOT NULL                                              | 原题库题目 ID  |
| question_type      | ENUM('CHOICE','TRUE_FALSE','FILL_BLANK','SHORT_ANSWER') | NOT NULL                                              | 区分查哪张题库表  |
| wrong_content      | TEXT                                                    |                                                       | 学生当时的错误答案 |
| wrong_count        | INT                                                     | DEFAULT 1                                             | 累计做错次数    |
| is_reviewed        | BOOLEAN                                                 | DEFAULT 0                                             | 是否已复习     |
|                    |                                                         | UNIQUE(student_id, source_question_id, question_type) | 同一题不重复收录  |
| created_at         | DATETIME                                                | DEFAULT CURRENT_TIMESTAMP                             |           |
| updated_at         | DATETIME                                                | DEFAULT CURRENT_TIMESTAMP ON UPDATE                   |           |

> WrongBook 依赖快照的 `source_question_id` 追溯到原题。即使原题被修改/删除导致 source_question_id 被置
> NULL，快照中仍保存了当时的题干和解析，错题回顾功能不受影响。

---

### 组卷规则（Phase 2）

**ExamRule** — 组卷规则

| 字段         | 类型       | 约束                                  | 说明                    |
|------------|----------|-------------------------------------|-----------------------|
| id         | BIGINT   | AUTO_INCREMENT PK                   |                       |
| exam_id    | BIGINT   | FK→Exam UNIQUE NOT NULL             | 1:1 考试                |
| rules_json | JSON     | NOT NULL                            | 规则配置（题型分布/难度比例/知识点覆盖） |
| created_at | DATETIME | DEFAULT CURRENT_TIMESTAMP           |                       |
| updated_at | DATETIME | DEFAULT CURRENT_TIMESTAMP ON UPDATE |                       |

`rules_json` 结构示例：

```json
{
  "sections": [
    {
      "type": "CHOICE",
      "count": 20,
      "scorePerQ": 2,
      "difficulty": {
        "easy": 10,
        "medium": 7,
        "hard": 3
      }
    },
    {
      "type": "TRUE_FALSE",
      "count": 10,
      "scorePerQ": 1,
      "difficulty": {
        "easy": 5,
        "medium": 3,
        "hard": 2
      }
    },
    {
      "type": "FILL_BLANK",
      "count": 5,
      "scorePerQ": 3,
      "difficulty": {
        "easy": 2,
        "medium": 2,
        "hard": 1
      }
    },
    {
      "type": "SHORT_ANSWER",
      "count": 2,
      "scorePerQ": 10
    }
  ],
  "knowledge_point_coverage": {
    "min_per_kp": 1,
    "exclude_recent_exam_count": 2
  }
}
```

---

## Phase 规划

| Phase 1                             | Phase 2        |
|-------------------------------------|----------------|
| Teacher、Student、Admin               | ExamRule       |
| 四种题型表、KnowledgePoint、四种KP关联表        | CheatLog       |
| Course、Clazz、CourseTeacher、CourseKP | 成绩分析看板         |
| Exam、ExamPaper、Section、四种快照表        | 智能组卷引擎         |
| Submission、四种 Answer 表              | WrongBook（错题本） |
