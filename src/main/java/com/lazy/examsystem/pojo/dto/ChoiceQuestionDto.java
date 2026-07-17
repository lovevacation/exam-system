package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.entity.Option;
import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.util.List;

@Data
public class ChoiceQuestionDto {
    private String stem;
    private List<Option> options;
    private Integer optionCount;
    private String questionType;
    private List<String> answer;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Visibility visibility;
    private List<Long> kpIds;
}
