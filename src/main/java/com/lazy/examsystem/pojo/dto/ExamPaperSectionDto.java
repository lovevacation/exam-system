package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.enums.QuestionType;
import lombok.Data;

@Data
public class ExamPaperSectionDto {
    private QuestionType type;
    private String title;
    private Integer count;
    private Integer scorePerQuestion;
    private Integer sortOrder;
}
