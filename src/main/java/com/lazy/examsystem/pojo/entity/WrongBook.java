package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.QuestionType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("wrong_book")
public class WrongBook {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long studentId;
    private Long sourceQuestionId;
    private QuestionType questionType;
    private String wrongContent;
    private Integer wrongCount;
    private Boolean isReviewed;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
