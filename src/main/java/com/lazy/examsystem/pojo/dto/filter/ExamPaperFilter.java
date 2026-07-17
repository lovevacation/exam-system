package com.lazy.examsystem.pojo.dto.filter;

import lombok.Data;

@Data
public class ExamPaperFilter {
    String name;
    Integer startYear;
    Integer endYear;
    String term;
    String courseName;
    Integer pageSize;
    Integer pageNum;
}
