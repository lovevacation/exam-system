package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.lazy.examsystem.pojo.vo.Option;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName(value = "exam_paper_choice_question", autoResultMap = true)
public class ExamPaperChoiceQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sectionId;
    private Long sourceQuestionId;
    private String stem;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Option> options;
    private Integer optionCount;
    private String answer;
    private String analysis;
    private Integer score;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Long> knowledgePointIds;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
