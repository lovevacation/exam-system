package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 课程-学生关联（M:N）。一门课程有哪些学生选课。
 */
@Data
@TableName("course_learner_rel")
public class CourseLearnerRel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long courseId;
    private Long learnerId;
    private LocalDateTime createdAt;
}
