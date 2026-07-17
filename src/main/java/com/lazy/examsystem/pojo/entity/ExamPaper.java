package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam_paper")
public class ExamPaper {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long examId;
    private String name;
    private Integer year;
    private String term;
    /**
     * 创建者，指向 account.id
     */
    private Long creatorId;
    /**
     * 冗余，创建者所属机构
     */
    private Long institutionId;
    private Visibility visibility;
    private Integer totalScore;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
