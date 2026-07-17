package com.lazy.examsystem.pojo.enums;

/**
 * 题库/试卷可见范围。
 * <pre>
 *   PRIVATE      — 仅创建教师本人可见
 *   TEACHER_ONLY — 创建教师 + 同机构其他教师可见（学生不可见）
 *   INSTITUTION  — 同机构全员可见（教师 + 学生）
 *   PUBLIC       — 全平台所有人可见
 * </pre>
 */
public enum Visibility {
    PRIVATE,
    TEACHER_ONLY,
    INSTITUTION,
    PUBLIC
}
