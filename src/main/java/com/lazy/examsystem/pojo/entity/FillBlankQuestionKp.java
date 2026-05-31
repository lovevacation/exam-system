package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("fill_blank_question_kp_rel")
public class FillBlankQuestionKp {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long fillBlankQuestionId;
    private Long knowledgePointId;
    private LocalDateTime createdAt;
}
