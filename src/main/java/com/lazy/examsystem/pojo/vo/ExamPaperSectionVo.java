package com.lazy.examsystem.pojo.vo;

import com.lazy.examsystem.pojo.enums.QuestionType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExamPaperSectionVo {
    private Long id;
    private QuestionType type;
    private String title;
    private Integer count;
    private Integer scorePerQuestion;
    private Integer sortOrder;
}
