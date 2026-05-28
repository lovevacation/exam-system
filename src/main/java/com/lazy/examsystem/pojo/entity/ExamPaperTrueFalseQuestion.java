package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper_true_false_question")
public class ExamPaperTrueFalseQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    private Boolean answer;
    private String analysis;
    private Integer score;
    private String knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
