package com.lazy.examsystem.pojo.vo;

import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExamPaperSummary {
    private Long id;
    private String name;
    private Integer year;
    private String term;
    private Integer totalScore;
    private Visibility visibility;
}
