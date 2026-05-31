package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.QuestionType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper_section")
public class ExamPaperSection {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long examPaperId;
    private QuestionType type;
    private String title;
    private Integer count;
    private Integer scorePerQuestion;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
