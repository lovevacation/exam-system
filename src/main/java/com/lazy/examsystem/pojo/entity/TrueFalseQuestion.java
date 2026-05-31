package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("true_false_question")
public class TrueFalseQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String stem;
    private Boolean answer;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Long teacherId;
    private Boolean isDeleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
