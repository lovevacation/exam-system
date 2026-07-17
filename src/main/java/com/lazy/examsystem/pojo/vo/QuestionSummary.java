package com.lazy.examsystem.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 四种题型统合简述。type 区分 CHOICE / TRUE_FALSE / FILL_BLANK / SHORT_ANSWER。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuestionSummary {
    private Long id;
    private String type;
    private String stem;
    private Integer difficulty;
    private Integer score;
}
