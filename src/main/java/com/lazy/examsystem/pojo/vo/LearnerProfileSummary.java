package com.lazy.examsystem.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LearnerProfileSummary {
    private Long id;
    private String name;
    private String studentNo;
    private String grade;
    private String major;
}
