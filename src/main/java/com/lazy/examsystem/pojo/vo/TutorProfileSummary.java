package com.lazy.examsystem.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TutorProfileSummary {
    private Long id;
    private String name;
    private String teacherNo;
    private String title;
}
