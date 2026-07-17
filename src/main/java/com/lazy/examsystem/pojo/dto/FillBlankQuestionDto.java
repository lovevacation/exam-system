package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.util.List;

@Data
public class FillBlankQuestionDto {
    private String stem;
    private Integer blankCount;
    private List<String> answer;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Visibility visibility;
    private List<Long> kpIds;
}
