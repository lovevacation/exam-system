package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("choice_question")
public class ChoiceQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String stem;
    private String options;
    private Integer optionCount;
    private String answer;
    private Integer difficulty;
    private Integer score;
    private String analysis;
    private Long teacherId;
    private Boolean deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
