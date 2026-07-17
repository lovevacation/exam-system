package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学生-班级关联（M:N）。一个学生可以属于多个班级。
 */
@Data
@TableName("learner_clazz_rel")
public class LearnerClazzRel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long learnerId;
    private Long clazzId;
    private LocalDateTime createdAt;
}
