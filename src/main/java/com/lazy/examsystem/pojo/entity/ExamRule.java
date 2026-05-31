package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.lazy.examsystem.pojo.vo.ExamRuleConfig;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName(value = "exam_rule", autoResultMap = true)
public class ExamRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long examId;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private ExamRuleConfig rulesJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
