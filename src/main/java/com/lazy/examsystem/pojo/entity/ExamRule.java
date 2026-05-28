package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_rule")
public class ExamRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long examId;
    private String rulesJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
