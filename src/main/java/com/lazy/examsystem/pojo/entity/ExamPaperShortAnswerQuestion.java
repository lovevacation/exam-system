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
@TableName(value = "exam_paper_short_answer_question", autoResultMap = true)
public class ExamPaperShortAnswerQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    private Integer subQuestionCount;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> referenceKeywords;
    private String scoringCriteria;
    private String analysis;
    private Integer score;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Long> knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
