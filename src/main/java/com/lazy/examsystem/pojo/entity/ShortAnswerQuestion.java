package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("short_answer_question")
public class ShortAnswerQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String stem;
    private Integer subQuestionCount;
    private String referenceKeywords;
    private String scoringCriteria;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Long teacherId;
    private Boolean deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
