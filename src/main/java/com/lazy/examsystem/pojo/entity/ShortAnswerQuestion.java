package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName(value = "short_answer_question", autoResultMap = true)
public class ShortAnswerQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String stem;
    private Integer subQuestionCount;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> referenceKeywords;
    private String scoringCriteria;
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
