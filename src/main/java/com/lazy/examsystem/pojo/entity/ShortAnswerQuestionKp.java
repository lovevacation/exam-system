package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("short_answer_question_kp")
public class ShortAnswerQuestionKp {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long saQuestionId;
    private Long knowledgePointId;
    private LocalDateTime createdAt;
}
