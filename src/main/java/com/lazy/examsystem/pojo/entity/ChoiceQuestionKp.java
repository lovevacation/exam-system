package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("choice_question_kp_rel")
public class ChoiceQuestionKp {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long choiceQuestionId;
    private Long knowledgePointId;
    private LocalDateTime createdAt;
}
