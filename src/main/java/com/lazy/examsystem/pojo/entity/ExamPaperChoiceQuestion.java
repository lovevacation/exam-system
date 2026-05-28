package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper_choice_question")
public class ExamPaperChoiceQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    private String options;
    private Integer optionCount;
    private String answer;
    private String analysis;
    private Integer score;
    private String knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
