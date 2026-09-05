-- =============================================================================
-- 在线考试系统 — 数据库建表脚本
-- 数据库: exam_system
-- MySQL 8.x / InnoDB / utf8mb4
-- =============================================================================

CREATE DATABASE IF NOT EXISTS exam_system
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE exam_system;

-- =============================================================================
-- 1. 用户与权限
-- =============================================================================

-- 机构/组织
CREATE TABLE institution (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '机构ID',
    name        VARCHAR(100)    NOT NULL                    COMMENT '机构名称',
    description VARCHAR(500)                                COMMENT '机构描述',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='机构/组织表';

-- 账号（纯登录认证，不存 profile 信息）
CREATE TABLE account (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '账号ID',
    username    VARCHAR(50)     NOT NULL UNIQUE             COMMENT '登录用户名',
    nickname    VARCHAR(50)                                 COMMENT '显示昵称',
    avatar      VARCHAR(255)                                COMMENT '头像URL',
    phone       VARCHAR(20)     UNIQUE                      COMMENT '手机号（可登录/找回密码）',
    email       VARCHAR(100)    UNIQUE                      COMMENT '邮箱（可登录/找回密码）',
    password        VARCHAR(255)    NOT NULL                    COMMENT 'BCrypt 编码密码',
    institution_id  BIGINT                                      COMMENT '所属机构，指向 institution.id。系统管理员为 null',
    role            ENUM('SYSTEM_ADMIN','INSTITUTION_ADMIN','TUTOR','LEARNER') NOT NULL  COMMENT '角色',
    enabled     TINYINT(1)      NOT NULL DEFAULT 1          COMMENT '启用状态 1-启用 0-禁用',
    jwt_version BIGINT          NOT NULL DEFAULT 0          COMMENT 'JWT版本号，用于强制下线（角色变更/封禁时+1）',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_account_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='账号表（纯登录认证）';

-- 教师
CREATE TABLE teacher (
    id              BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '教师ID',
    account_id      BIGINT          UNIQUE                      COMMENT '关联账号ID（可选）',
    institution_id  BIGINT                                      COMMENT '所属机构，指向 institution.id',
    visibility      VARCHAR(20)     NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围',
    teacher_no      VARCHAR(30)     NOT NULL UNIQUE             COMMENT '工号',
    name            VARCHAR(50)     NOT NULL                    COMMENT '姓名',
    avatar          VARCHAR(255)                                COMMENT '头像URL',
    title           VARCHAR(100)                                COMMENT '头衔（如"高级工程师"）',
    bio             TEXT                                        COMMENT '个人简介',
    subjects        JSON                                        COMMENT '擅长领域 ["数学","算法"]',
    email           VARCHAR(100)                                COMMENT '联系邮箱（与登录邮箱用途不同）',
    phone           VARCHAR(20)                                 COMMENT '联系电话（与登录手机号用途不同）',
    website         VARCHAR(255)                                COMMENT '个人网站/博客',
    github          VARCHAR(100)                                COMMENT 'GitHub 用户名',
    question_count  INT             NOT NULL DEFAULT 0          COMMENT '贡献题目数（冗余）',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_teacher_account FOREIGN KEY (account_id) REFERENCES account(id),
    CONSTRAINT fk_teacher_inst FOREIGN KEY (institution_id) REFERENCES institution(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='教师表';

-- 学生
CREATE TABLE student (
    id              BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '学生ID',
    account_id      BIGINT          UNIQUE                      COMMENT '关联账号ID（可选）',
    institution_id  BIGINT                                      COMMENT '所属机构，指向 institution.id',
    visibility      VARCHAR(20)     NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围',
    student_no      VARCHAR(30)     NOT NULL UNIQUE             COMMENT '学号',
    name            VARCHAR(50)     NOT NULL                    COMMENT '姓名',
    nickname        VARCHAR(50)                                 COMMENT '显示昵称',
    avatar          VARCHAR(255)                                COMMENT '头像URL',
    bio             TEXT                                        COMMENT '个人简介',
    grade           VARCHAR(50)                                 COMMENT '年级（如"大三"/"研二"）',
    major           VARCHAR(100)                                COMMENT '专业（如"计算机科学"）',
    github          VARCHAR(100)                                COMMENT 'GitHub 用户名',
    email           VARCHAR(100)                                COMMENT '联系邮箱',
    phone           VARCHAR(20)                                 COMMENT '联系电话',
    points          INT             NOT NULL DEFAULT 0          COMMENT '积分（学习激励）',
    question_count  INT             NOT NULL DEFAULT 0          COMMENT '贡献题目数（冗余）',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_student_account FOREIGN KEY (account_id) REFERENCES account(id),
    CONSTRAINT fk_student_inst FOREIGN KEY (institution_id) REFERENCES institution(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学生表';

-- 管理员
CREATE TABLE admin (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '管理员ID',
    account_id  BIGINT          UNIQUE                      COMMENT '关联账号ID（可选）',
    admin_no    VARCHAR(30)     NOT NULL UNIQUE             COMMENT '管理员号',
    name        VARCHAR(50)     NOT NULL                    COMMENT '姓名',
    avatar      VARCHAR(255)                                COMMENT '头像URL',
    email       VARCHAR(100)                                COMMENT '联系邮箱',
    phone       VARCHAR(20)                                 COMMENT '联系电话',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_admin_account FOREIGN KEY (account_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='管理员表';

-- =============================================================================
-- 1.2 权限体系
-- =============================================================================

-- 角色
CREATE TABLE role (
    id    BIGINT       AUTO_INCREMENT PRIMARY KEY COMMENT '角色ID',
    name  VARCHAR(50)  NOT NULL UNIQUE             COMMENT '角色标识',
    label VARCHAR(50)                              COMMENT '显示名称（如"课程创建者"）',
    institution_id BIGINT                              COMMENT '机构ID',
    CONSTRAINT fk_role_inst FOREIGN KEY (institution_id) REFERENCES institution(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色表';

-- 权限字
CREATE TABLE permission (
    id   BIGINT        AUTO_INCREMENT PRIMARY KEY COMMENT '权限ID',
    code VARCHAR(100)  NOT NULL UNIQUE             COMMENT '权限码（如 exam:create）'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='权限字表';

-- Profile 与角色关联（M:N，适用三种 Profile 类型）
CREATE TABLE profile_role_rel (
    id           BIGINT      AUTO_INCREMENT PRIMARY KEY COMMENT '关联ID',
    profile_id   BIGINT      NOT NULL                   COMMENT 'Profile ID',
    profile_type VARCHAR(20) NOT NULL                   COMMENT 'Profile 类型 STUDENT/TEACHER/ADMIN',
    role_id      BIGINT      NOT NULL                   COMMENT '角色ID',
    UNIQUE KEY uk_pr (profile_id, profile_type, role_id),
    CONSTRAINT fk_pr_role FOREIGN KEY (role_id) REFERENCES role(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Profile-角色关联表（M:N）';

-- 角色与权限关联（M:N）
CREATE TABLE role_permission_rel (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '关联ID',
    role_id       BIGINT NOT NULL                   COMMENT '角色ID',
    permission_id BIGINT NOT NULL                   COMMENT '权限ID',
    UNIQUE KEY uk_rp (role_id, permission_id),
    CONSTRAINT fk_rp_role       FOREIGN KEY (role_id)       REFERENCES role(id)       ON DELETE CASCADE,
    CONSTRAINT fk_rp_permission FOREIGN KEY (permission_id) REFERENCES permission(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-权限关联表（M:N）';

-- =============================================================================
-- 2. 课程与班级
-- =============================================================================

-- 课程
CREATE TABLE course (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '课程ID',
    name            VARCHAR(100)    NOT NULL                    COMMENT '课程名称',
    description     VARCHAR(500)                                COMMENT '课程描述',
    creator_id      BIGINT                                      COMMENT '创建者，指向 account.id',
    institution_id  BIGINT                                      COMMENT '冗余-所属机构',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='课程表';

-- 课程-教师关联（M:N）
CREATE TABLE course_teacher_rel (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    course_id   BIGINT          NOT NULL                    COMMENT '课程ID',
    teacher_id  BIGINT          NOT NULL                    COMMENT '教师ID',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    UNIQUE KEY uk_course_teacher_rel (course_id, teacher_id),
    CONSTRAINT fk_ctr_course  FOREIGN KEY (course_id)  REFERENCES course(id),
    CONSTRAINT fk_ctr_teacher FOREIGN KEY (teacher_id) REFERENCES teacher(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='课程-教师关联表（M:N）';

-- 班级
CREATE TABLE clazz (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '班级ID',
    name            VARCHAR(100)    NOT NULL                    COMMENT '班级名称',
    grade           VARCHAR(50)                                 COMMENT '年级（如 2024级）',
    creator_id      BIGINT                                      COMMENT '创建者，指向 account.id',
    institution_id  BIGINT                                      COMMENT '冗余-所属机构',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='班级表';

-- 学生-班级关联（M:N，一个学生可以属于多个班级）
CREATE TABLE learner_clazz_rel (
    id          BIGINT  AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    learner_id  BIGINT  NOT NULL                    COMMENT '学生ID',
    clazz_id    BIGINT  NOT NULL                    COMMENT '班级ID',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_learner_clazz (learner_id, clazz_id),
    CONSTRAINT fk_lcr_learner FOREIGN KEY (learner_id) REFERENCES student(id) ON DELETE CASCADE,
    CONSTRAINT fk_lcr_clazz   FOREIGN KEY (clazz_id)   REFERENCES clazz(id)   ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学生-班级关联表（M:N）';

-- =============================================================================
-- 3. 题库
-- =============================================================================

-- 知识点
CREATE TABLE knowledge_point (
    id          BIGINT          AUTO_INCREMENT PRIMARY KEY  COMMENT '知识点ID',
    name        VARCHAR(200)    NOT NULL                    COMMENT '知识点名称',
    description VARCHAR(500)                                COMMENT '知识点描述',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识点表';

-- 课程-知识点关联（M:N）
CREATE TABLE course_knowledge_point_rel (
    id                  BIGINT    AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    course_id           BIGINT    NOT NULL                    COMMENT '课程ID',
    knowledge_point_id  BIGINT    NOT NULL                    COMMENT '知识点ID',
    created_at          DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_course_kp_rel (course_id, knowledge_point_id),
    CONSTRAINT fk_ckpr_course FOREIGN KEY (course_id) REFERENCES course(id),
    CONSTRAINT fk_ckpr_kp     FOREIGN KEY (knowledge_point_id) REFERENCES knowledge_point(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='课程-知识点关联表（M:N）';

-- 选择题
CREATE TABLE choice_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '题目ID',
    stem                TEXT          NOT NULL                    COMMENT '题干',
    options             JSON          NOT NULL                    COMMENT '选项 [{"id":1,"text":"选项内容"},...]，id题内唯一从1递增，label由前端按序生成',
    option_count        TINYINT       NOT NULL                    COMMENT '选项数目',
    question_type       VARCHAR(10)   NOT NULL DEFAULT 'SINGLE'   COMMENT '题目类型 SINGLE-单选 MULTIPLE-多选',
    answer              JSON          NOT NULL                    COMMENT '正确答案（存option_id数组，如 ["1"] 或 ["1","3"]）',
    difficulty          TINYINT       NOT NULL DEFAULT 1          COMMENT '难度 1-简单 2-中等 3-困难',
    score               INT           NOT NULL DEFAULT 0          COMMENT '建议分值',
    analysis            TEXT                                      COMMENT '题目解析',
    creator_id          BIGINT        NOT NULL                    COMMENT '创建者 account.id',
    institution_id      BIGINT                                    COMMENT '冗余-所属机构ID（创建时从教师表复制）',
    visibility          VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围 PRIVATE-私有 PUBLIC-公开',
    is_deleted          TINYINT(1)    NOT NULL DEFAULT 0          COMMENT '软删除 1-已删除 0-正常',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_cq_kp (creator_id),
    INDEX idx_cq_deleted (is_deleted),
    CONSTRAINT fk_cq_creator FOREIGN KEY (creator_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='选择题表';

-- 选择题-知识点关联（M:N）
CREATE TABLE choice_question_kp_rel (
    id                  BIGINT    AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    choice_question_id  BIGINT    NOT NULL                    COMMENT '选择题ID',
    knowledge_point_id  BIGINT    NOT NULL                    COMMENT '知识点ID',
    created_at          DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_cq_kp_rel (choice_question_id, knowledge_point_id),
    CONSTRAINT fk_cqkpr_question FOREIGN KEY (choice_question_id) REFERENCES choice_question(id),
    CONSTRAINT fk_cqkpr_kp       FOREIGN KEY (knowledge_point_id) REFERENCES knowledge_point(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='选择题-知识点关联表（M:N）';

-- 判断题
CREATE TABLE true_false_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '题目ID',
    stem                TEXT          NOT NULL                    COMMENT '题干',
    answer              TINYINT(1)    NOT NULL                    COMMENT '正确答案 1-true 0-false',
    difficulty          TINYINT       NOT NULL DEFAULT 1          COMMENT '难度 1-简单 2-中等 3-困难',
    score               INT           NOT NULL DEFAULT 0          COMMENT '建议分值',
    analysis            TEXT                                      COMMENT '题目解析',
    creator_id          BIGINT        NOT NULL                    COMMENT '创建者 account.id',
    institution_id      BIGINT                                    COMMENT '冗余-所属机构ID（创建时从教师表复制）',
    visibility          VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围 PRIVATE-私有 PUBLIC-公开',
    is_deleted          TINYINT(1)    NOT NULL DEFAULT 0          COMMENT '软删除 1-已删除 0-正常',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_tfq_deleted (is_deleted),
    CONSTRAINT fk_tfq_creator FOREIGN KEY (creator_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='判断题表';

-- 判断题-知识点关联（M:N）
CREATE TABLE true_false_question_kp_rel (
    id                      BIGINT    AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    true_false_question_id          BIGINT    NOT NULL                    COMMENT '判断题ID',
    knowledge_point_id      BIGINT    NOT NULL                    COMMENT '知识点ID',
    created_at              DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_tfq_kp_rel (true_false_question_id, knowledge_point_id),
    CONSTRAINT fk_tfqkpr_question FOREIGN KEY (true_false_question_id) REFERENCES true_false_question(id),
    CONSTRAINT fk_tfqkpr_kp       FOREIGN KEY (knowledge_point_id) REFERENCES knowledge_point(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='判断题-知识点关联表（M:N）';

-- 填空题
CREATE TABLE fill_blank_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '题目ID',
    stem                TEXT          NOT NULL                    COMMENT '题干（用 ___ 或 {blank} 标记空位）',
    blank_count         TINYINT       NOT NULL                    COMMENT '空位数量',
    answer              JSON          NOT NULL                    COMMENT '正确答案 ["答案1","答案2"]，按空位顺序',
    difficulty          TINYINT       NOT NULL DEFAULT 1          COMMENT '难度 1-简单 2-中等 3-困难',
    score               INT           NOT NULL DEFAULT 0          COMMENT '建议分值',
    analysis            TEXT                                      COMMENT '题目解析',
    creator_id          BIGINT        NOT NULL                    COMMENT '创建者 account.id',
    institution_id      BIGINT                                    COMMENT '冗余-所属机构ID（创建时从教师表复制）',
    visibility          VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围 PRIVATE-私有 PUBLIC-公开',
    is_deleted          TINYINT(1)    NOT NULL DEFAULT 0          COMMENT '软删除 1-已删除 0-正常',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_fbq_deleted (is_deleted),
    CONSTRAINT fk_fbq_creator FOREIGN KEY (creator_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='填空题表';

-- 填空题-知识点关联（M:N）
CREATE TABLE fill_blank_question_kp_rel (
    id                  BIGINT    AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    fill_blank_question_id      BIGINT    NOT NULL                    COMMENT '填空题ID',
    knowledge_point_id  BIGINT    NOT NULL                    COMMENT '知识点ID',
    created_at          DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_fbq_kp_rel (fill_blank_question_id, knowledge_point_id),
    CONSTRAINT fk_fbqkpr_question FOREIGN KEY (fill_blank_question_id) REFERENCES fill_blank_question(id),
    CONSTRAINT fk_fbqkpr_kp       FOREIGN KEY (knowledge_point_id) REFERENCES knowledge_point(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='填空题-知识点关联表（M:N）';

-- 简答题
CREATE TABLE short_answer_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '题目ID',
    stem                TEXT          NOT NULL                    COMMENT '题干',
    sub_question_count  TINYINT       NOT NULL DEFAULT 1          COMMENT '子问题数（一道简答题可含多小问）',
    reference_keywords  JSON                                      COMMENT '参考关键词 ["关键词1","关键词2"]',
    scoring_criteria    TEXT                                      COMMENT '评分标准/参考答案',
    difficulty          TINYINT       NOT NULL DEFAULT 1          COMMENT '难度 1-简单 2-中等 3-困难',
    score               INT           NOT NULL DEFAULT 0          COMMENT '建议分值',
    analysis            TEXT                                      COMMENT '题目解析',
    creator_id          BIGINT        NOT NULL                    COMMENT '创建者 account.id',
    institution_id      BIGINT                                    COMMENT '冗余-所属机构ID（创建时从教师表复制）',
    visibility          VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围 PRIVATE-私有 PUBLIC-公开',
    is_deleted          TINYINT(1)    NOT NULL DEFAULT 0          COMMENT '软删除 1-已删除 0-正常',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_saq_deleted (is_deleted),
    CONSTRAINT fk_saq_creator FOREIGN KEY (creator_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简答题表';

-- 简答题-知识点关联（M:N）
CREATE TABLE short_answer_question_kp_rel (
    id                  BIGINT    AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    short_answer_question_id      BIGINT    NOT NULL                    COMMENT '简答题ID',
    knowledge_point_id  BIGINT    NOT NULL                    COMMENT '知识点ID',
    created_at          DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_saq_kp_rel (short_answer_question_id, knowledge_point_id),
    CONSTRAINT fk_saqkpr_question FOREIGN KEY (short_answer_question_id) REFERENCES short_answer_question(id),
    CONSTRAINT fk_saqkpr_kp       FOREIGN KEY (knowledge_point_id) REFERENCES knowledge_point(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简答题-知识点关联表（M:N）';

-- =============================================================================
-- 4. 考试
-- =============================================================================

-- 考试
CREATE TABLE exam (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '考试ID',
    title       VARCHAR(200)  NOT NULL                    COMMENT '考试名称',
    description TEXT                                      COMMENT '考试说明/注意事项',
    start_time  DATETIME      NOT NULL                    COMMENT '考试开始时间',
    end_time    DATETIME      NOT NULL                    COMMENT '考试结束时间',
    duration    INT           NOT NULL                    COMMENT '考试时长（分钟），冗余字段方便前端倒计时',
    status      ENUM('DRAFT','PUBLISHED','IN_PROGRESS','FINISHED')
                              NOT NULL DEFAULT 'DRAFT'    COMMENT '状态：草稿/已发布/进行中/已结束',
    course_id   BIGINT        NOT NULL                    COMMENT '所属课程ID',
    creator_id  BIGINT        NOT NULL                    COMMENT '创建者 account.id',
    institution_id BIGINT                                 COMMENT '冗余-创建者所属机构',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_exam_status (status),
    INDEX idx_exam_course (course_id),
    INDEX idx_exam_start_time (start_time),
    CONSTRAINT fk_exam_course  FOREIGN KEY (course_id)  REFERENCES course(id),
    CONSTRAINT fk_exam_creator FOREIGN KEY (creator_id) REFERENCES account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='考试表';

-- 课程-学生关联（M:N，一门课程有哪些学生选课）
CREATE TABLE course_learner_rel (
    id          BIGINT  AUTO_INCREMENT PRIMARY KEY  COMMENT '关联ID',
    course_id   BIGINT  NOT NULL                    COMMENT '课程ID',
    learner_id  BIGINT  NOT NULL                    COMMENT '学生ID',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_course_learner (course_id, learner_id),
    CONSTRAINT fk_clr_course  FOREIGN KEY (course_id)  REFERENCES course(id)  ON DELETE CASCADE,
    CONSTRAINT fk_clr_learner FOREIGN KEY (learner_id) REFERENCES student(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='课程-学生关联表（M:N）';

-- 试卷（多张试卷可属同一考试 → 多试卷池）
CREATE TABLE exam_paper (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '试卷ID',
    exam_id     BIGINT        NOT NULL                    COMMENT '所属考试ID（多张试卷可属同一考试）',
    name        VARCHAR(200)  NOT NULL                    COMMENT '试卷名称（如 "期末数学-A卷"）',
    year        INT                                       COMMENT '年份（如 2024）',
    term        VARCHAR(50)                               COMMENT '学期/期次（如 "春季"、"上半年"、"考研"）',
    creator_id      BIGINT                                    COMMENT '创建者 account.id',
    institution_id  BIGINT                                    COMMENT '冗余-所属机构ID',
    visibility  VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'  COMMENT '公开范围 PRIVATE-私有 PUBLIC-公开',
    total_score INT           NOT NULL DEFAULT 0          COMMENT '总分（由 Section 汇总计算）',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_ep_exam (exam_id),
    CONSTRAINT fk_ep_exam FOREIGN KEY (exam_id) REFERENCES exam(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='试卷表（Exam 1:N ExamPaper）';

-- 题型框架（弱实体，属于 ExamPaper）
CREATE TABLE exam_paper_section (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '题型框架ID',
    exam_paper_id            BIGINT        NOT NULL                    COMMENT '所属试卷ID',
    type                ENUM('CHOICE','TRUE_FALSE','FILL_BLANK','SHORT_ANSWER')
                                      NOT NULL                    COMMENT '题型',
    title               VARCHAR(100)  NOT NULL                    COMMENT '题型标题（如 "一、选择题（每题2分，共20题）"）',
    count               INT           NOT NULL                    COMMENT '该题型题目数量',
    score_per_question  INT           NOT NULL                    COMMENT '该题型每题分值',
    sort_order          INT           NOT NULL DEFAULT 0          COMMENT '排序（题型在试卷中的出现顺序）',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_eps_paper (exam_paper_id),
    CONSTRAINT fk_eps_paper FOREIGN KEY (exam_paper_id) REFERENCES exam_paper(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='题型框架表（弱实体，属于 ExamPaper）';

-- 选择题快照（发布考试时从 choice_question 复制，与题库解耦）
CREATE TABLE exam_paper_choice_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '快照题目ID',
    section_id          BIGINT        NOT NULL                    COMMENT '所属题型框架ID',
    source_question_id  BIGINT        NULL                        COMMENT '原题库题目ID（可空，原题删除后置NULL，快照数据不受影响）',
    stem                TEXT          NOT NULL                    COMMENT '题干快照',
    options             JSON          NOT NULL                    COMMENT '选项快照 [{"id":1,"text":"..."},...]，id题内唯一从1递增',
    option_count        TINYINT       NOT NULL                    COMMENT '选项数目快照',
    question_type       VARCHAR(10)   NOT NULL DEFAULT 'SINGLE'   COMMENT '题目类型快照 SINGLE-单选 MULTIPLE-多选',
    answer              JSON          NOT NULL                    COMMENT '正确答案快照（存option_id数组，如 ["1"] 或 ["1","3"]）',
    analysis            TEXT                                      COMMENT '解析快照',
    score               INT           NOT NULL                    COMMENT '实际分值',
    knowledge_point_ids JSON                                      COMMENT '知识点ID数组快照 [1, 2]',
    sort_order          INT           NOT NULL DEFAULT 0          COMMENT 'Section 内排序',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_epcq_section (section_id),
    INDEX idx_epcq_source (source_question_id),
    CONSTRAINT fk_epcq_section FOREIGN KEY (section_id) REFERENCES exam_paper_section(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='选择题快照表（弱实体，属于 ExamPaperSection）';

-- 判断题快照
CREATE TABLE exam_paper_true_false_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '快照题目ID',
    section_id          BIGINT        NOT NULL                    COMMENT '所属题型框架ID',
    source_question_id  BIGINT        NULL                        COMMENT '原题库题目ID（可空）',
    stem                TEXT          NOT NULL                    COMMENT '题干快照',
    answer              TINYINT(1)    NOT NULL                    COMMENT '正确答案快照 1-true 0-false',
    analysis            TEXT                                      COMMENT '解析快照',
    score               INT           NOT NULL                    COMMENT '实际分值',
    knowledge_point_ids JSON                                      COMMENT '知识点ID数组快照 [1, 2]',
    sort_order          INT           NOT NULL DEFAULT 0          COMMENT 'Section 内排序',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_eptfq_section (section_id),
    INDEX idx_eptfq_source (source_question_id),
    CONSTRAINT fk_eptfq_section FOREIGN KEY (section_id) REFERENCES exam_paper_section(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='判断题快照表（弱实体，属于 ExamPaperSection）';

-- 填空题快照
CREATE TABLE exam_paper_fill_blank_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '快照题目ID',
    section_id          BIGINT        NOT NULL                    COMMENT '所属题型框架ID',
    source_question_id  BIGINT        NULL                        COMMENT '原题库题目ID（可空）',
    stem                TEXT          NOT NULL                    COMMENT '题干快照',
    blank_count         TINYINT       NOT NULL                    COMMENT '空位数快照',
    answer              JSON          NOT NULL                    COMMENT '正确答案快照 ["答案1","答案2"]',
    analysis            TEXT                                      COMMENT '解析快照',
    score               INT           NOT NULL                    COMMENT '实际分值',
    knowledge_point_ids JSON                                      COMMENT '知识点ID数组快照 [1, 2]',
    sort_order          INT           NOT NULL DEFAULT 0          COMMENT 'Section 内排序',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_epfbq_section (section_id),
    INDEX idx_epfbq_source (source_question_id),
    CONSTRAINT fk_epfbq_section FOREIGN KEY (section_id) REFERENCES exam_paper_section(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='填空题快照表（弱实体，属于 ExamPaperSection）';

-- 简答题快照
CREATE TABLE exam_paper_short_answer_question (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '快照题目ID',
    section_id          BIGINT        NOT NULL                    COMMENT '所属题型框架ID',
    source_question_id  BIGINT        NULL                        COMMENT '原题库题目ID（可空）',
    stem                TEXT          NOT NULL                    COMMENT '题干快照',
    sub_question_count  TINYINT       NOT NULL DEFAULT 1          COMMENT '子问题数快照',
    reference_keywords  JSON                                      COMMENT '参考关键词快照',
    scoring_criteria    TEXT                                      COMMENT '评分标准快照',
    analysis            TEXT                                      COMMENT '解析快照',
    score               INT           NOT NULL                    COMMENT '实际分值',
    knowledge_point_ids JSON                                      COMMENT '知识点ID数组快照 [1, 2]',
    sort_order          INT           NOT NULL DEFAULT 0          COMMENT 'Section 内排序',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_epsaq_section (section_id),
    INDEX idx_epsaq_source (source_question_id),
    CONSTRAINT fk_epsaq_section FOREIGN KEY (section_id) REFERENCES exam_paper_section(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简答题快照表（弱实体，属于 ExamPaperSection）';

-- =============================================================================
-- 5. 作答与评分
-- =============================================================================

-- 答卷
CREATE TABLE submission (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '答卷ID',
    exam_id     BIGINT        NOT NULL                    COMMENT '所属考试ID',
    exam_paper_id    BIGINT        NOT NULL                    COMMENT '被分配到的试卷ID',
    student_id  BIGINT        NOT NULL                    COMMENT '作答学生ID',
    status      ENUM('ANSWERING','SUBMITTED','GRADED')
                              NOT NULL DEFAULT 'ANSWERING' COMMENT '状态：作答中/已交卷/已评分',
    total_score INT                                       COMMENT '总分（交卷时算客观题，阅卷后更新主观题）',
    submit_time DATETIME                                  COMMENT '交卷时间',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_submission_exam_student (exam_id, student_id),
    INDEX idx_submission_paper (exam_paper_id),
    INDEX idx_submission_status (status),
    CONSTRAINT fk_sub_exam    FOREIGN KEY (exam_id)    REFERENCES exam(id)       ON DELETE CASCADE,
    CONSTRAINT fk_sub_paper   FOREIGN KEY (exam_paper_id)   REFERENCES exam_paper(id)  ON DELETE CASCADE,
    CONSTRAINT fk_sub_student FOREIGN KEY (student_id) REFERENCES student(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='答卷表';

-- 选择题作答
CREATE TABLE choice_answer (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '作答ID',
    submission_id   BIGINT        NOT NULL                    COMMENT '所属答卷ID',
    question_id     BIGINT        NOT NULL                    COMMENT '对应快照题目ID（exam_paper_choice_question）',
    content         VARCHAR(10)   NOT NULL                    COMMENT '所选选项id（如 "1"）',
    score           INT                                       COMMENT '得分（系统自动评分后填入）',
    scored_by       BIGINT        NULL                        COMMENT '阅卷教师ID（选择题始终NULL，由系统自动评分）',
    answered_at     DATETIME                                  COMMENT '作答时间戳（答题轨迹）',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_ca_submission (submission_id),
    INDEX idx_ca_question (question_id),
    UNIQUE KEY uk_ca_sub_q (submission_id, question_id),
    CONSTRAINT fk_ca_submission FOREIGN KEY (submission_id) REFERENCES submission(id)               ON DELETE CASCADE,
    CONSTRAINT fk_ca_question   FOREIGN KEY (question_id)   REFERENCES exam_paper_choice_question(id) ON DELETE CASCADE,
    CONSTRAINT fk_ca_scored_by  FOREIGN KEY (scored_by)     REFERENCES teacher(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='选择题作答表';

-- 判断题作答
CREATE TABLE true_false_answer (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '作答ID',
    submission_id   BIGINT        NOT NULL                    COMMENT '所属答卷ID',
    question_id     BIGINT        NOT NULL                    COMMENT '对应快照题目ID（exam_paper_true_false_question）',
    content         TINYINT(1)    NOT NULL                    COMMENT '作答 true/false',
    score           INT                                       COMMENT '得分（系统自动评分后填入）',
    scored_by       BIGINT        NULL                        COMMENT '阅卷教师ID（判断题始终NULL，由系统自动评分）',
    answered_at     DATETIME                                  COMMENT '作答时间戳（答题轨迹）',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_tfa_submission (submission_id),
    INDEX idx_tfa_question (question_id),
    UNIQUE KEY uk_tfa_sub_q (submission_id, question_id),
    CONSTRAINT fk_tfa_submission FOREIGN KEY (submission_id) REFERENCES submission(id)                     ON DELETE CASCADE,
    CONSTRAINT fk_tfa_question   FOREIGN KEY (question_id)   REFERENCES exam_paper_true_false_question(id) ON DELETE CASCADE,
    CONSTRAINT fk_tfa_scored_by  FOREIGN KEY (scored_by)     REFERENCES teacher(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='判断题作答表';

-- 填空题作答
CREATE TABLE fill_blank_answer (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '作答ID',
    submission_id   BIGINT        NOT NULL                    COMMENT '所属答卷ID',
    question_id     BIGINT        NOT NULL                    COMMENT '对应快照题目ID（exam_paper_fill_blank_question）',
    content         JSON                                      COMMENT '作答内容 ["填的答案1","填的答案2"]',
    score           INT                                       COMMENT '得分（自动/手动评分后填入）',
    scored_by       BIGINT        NULL                        COMMENT '阅卷教师ID（自动评分时为NULL，手动阅卷时填入教师ID）',
    answered_at     DATETIME                                  COMMENT '作答时间戳（答题轨迹）',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_fba_submission (submission_id),
    INDEX idx_fba_question (question_id),
    UNIQUE KEY uk_fba_sub_q (submission_id, question_id),
    CONSTRAINT fk_fba_submission FOREIGN KEY (submission_id) REFERENCES submission(id)                    ON DELETE CASCADE,
    CONSTRAINT fk_fba_question   FOREIGN KEY (question_id)   REFERENCES exam_paper_fill_blank_question(id) ON DELETE CASCADE,
    CONSTRAINT fk_fba_scored_by  FOREIGN KEY (scored_by)     REFERENCES teacher(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='填空题作答表';

-- 简答题作答
CREATE TABLE short_answer_answer (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '作答ID',
    submission_id   BIGINT        NOT NULL                    COMMENT '所属答卷ID',
    question_id     BIGINT        NOT NULL                    COMMENT '对应快照题目ID（exam_paper_short_answer_question）',
    content         TEXT                                      COMMENT '学生作答文本',
    score           INT                                       COMMENT '得分（教师阅卷后填入）',
    scored_by       BIGINT        NULL                        COMMENT '阅卷教师ID（阅卷后填入）',
    answered_at     DATETIME                                  COMMENT '作答时间戳（答题轨迹）',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_saa_submission (submission_id),
    INDEX idx_saa_question (question_id),
    UNIQUE KEY uk_saa_sub_q (submission_id, question_id),
    CONSTRAINT fk_saa_submission FOREIGN KEY (submission_id) REFERENCES submission(id)                      ON DELETE CASCADE,
    CONSTRAINT fk_saa_question   FOREIGN KEY (question_id)   REFERENCES exam_paper_short_answer_question(id) ON DELETE CASCADE,
    CONSTRAINT fk_saa_scored_by  FOREIGN KEY (scored_by)     REFERENCES teacher(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简答题作答表';

-- =============================================================================
-- 6. 监考（Phase 2）
-- =============================================================================

CREATE TABLE cheat_log (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '日志ID',
    submission_id   BIGINT        NOT NULL                    COMMENT '所属答卷ID',
    type            ENUM('TAB_SWITCH','IP_MISMATCH') NOT NULL COMMENT '异常类型：切屏/IP不一致',
    detail          VARCHAR(500)                              COMMENT '详情描述（如切出次数、IP地址变更记录）',
    occurred_at     DATETIME      NOT NULL                    COMMENT '异常发生时间',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_cl_submission (submission_id),
    INDEX idx_cl_type (type),
    CONSTRAINT fk_cl_submission FOREIGN KEY (submission_id) REFERENCES submission(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='作弊检测日志表（Phase 2）';

-- =============================================================================
-- 7. 学习帮手（Phase 2）
-- =============================================================================

CREATE TABLE wrong_book (
    id                  BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '错题本ID',
    student_id          BIGINT        NOT NULL                    COMMENT '所属学生ID',
    source_question_id  BIGINT        NOT NULL                    COMMENT '原题库题目ID',
    question_type       ENUM('CHOICE','TRUE_FALSE','FILL_BLANK','SHORT_ANSWER')
                                      NOT NULL                    COMMENT '题型（区分查哪张题库表）',
    wrong_content       TEXT                                      COMMENT '学生当时的错误答案',
    wrong_count         INT           NOT NULL DEFAULT 1          COMMENT '累计做错次数',
    is_reviewed         TINYINT(1)    NOT NULL DEFAULT 0          COMMENT '是否已复习 1-已复习 0-未复习',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间（首次收录时间）',
    updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_wb_student_q (student_id, source_question_id, question_type),
    INDEX idx_wb_reviewed (student_id, is_reviewed),
    CONSTRAINT fk_wb_student FOREIGN KEY (student_id) REFERENCES student(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='错题本表（Phase 2）';

-- =============================================================================
-- 8. 组卷规则（Phase 2）
-- =============================================================================

CREATE TABLE exam_rule (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY  COMMENT '规则ID',
    exam_id     BIGINT        NOT NULL UNIQUE             COMMENT '所属考试ID（1:1）',
    rules_json  JSON          NOT NULL                    COMMENT '组卷规则配置（题型分布/难度比例/知识点覆盖）',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP           COMMENT '创建时间',
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_er_exam FOREIGN KEY (exam_id) REFERENCES exam(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='组卷规则表（Phase 2）';

-- =============================================================================
-- 完成
-- =============================================================================
