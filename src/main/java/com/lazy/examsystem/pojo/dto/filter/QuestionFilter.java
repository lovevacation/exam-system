package com.lazy.examsystem.pojo.dto.filter;

import lombok.Data;

@Data
public class QuestionFilter {
    public String name;
    public String type;
    public String courseName;
    public Integer startDifficulty;
    public Integer endDifficulty;
    public String knowledgePoint;
    public Integer pageSize;
    public Integer pageNum;
}
