package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

@Data
public class ExamPaperDto {
    private Long examId;
    private String name;
    private Integer year;
    private String term;
    private Visibility visibility;
}
