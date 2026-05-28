package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper_short_answer_question")
public class ExamPaperShortAnswerQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    private Integer subQuestionCount;
    private String referenceKeywords;
    private String scoringCriteria;
    private String analysis;
    private Integer score;
    private String knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
