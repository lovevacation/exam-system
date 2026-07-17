package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.util.List;

@Data
public class ShortAnswerQuestionDto {
    private String stem;
    private Integer subQuestionCount;
    private List<String> referenceKeywords;
    private String scoringCriteria;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Visibility visibility;
    private List<Long> kpIds;
}
