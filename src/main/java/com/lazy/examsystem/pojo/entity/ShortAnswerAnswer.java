package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("short_answer_answer")
public class ShortAnswerAnswer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long submissionId;
    private Long questionId;
    private String content;
    private Integer score;
    private Long scoredBy;
    private LocalDateTime answeredAt;
    private LocalDateTime createdAt;
}
