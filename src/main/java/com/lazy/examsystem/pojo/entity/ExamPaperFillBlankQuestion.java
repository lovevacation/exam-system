package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper_fill_blank_question")
public class ExamPaperFillBlankQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    private Integer blankCount;
    private String answer;
    private String analysis;
    private Integer score;
    private String knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
