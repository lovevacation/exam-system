package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName(value = "fill_blank_answer", autoResultMap = true)
public class FillBlankAnswer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long submissionId;
    private Long questionId;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> content;
    private Integer score;
    private Long scoredBy;
    private LocalDateTime answeredAt;
    private LocalDateTime createdAt;
}
