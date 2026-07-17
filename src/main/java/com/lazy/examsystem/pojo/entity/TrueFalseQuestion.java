package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.Visibility;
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
    /**
     * 创建者，指向 account.id
     */
    private Long creatorId;
    /**
     * 冗余，创建者所属机构
     */
    private Long institutionId;
    private Visibility visibility;
    private Boolean isDeleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
