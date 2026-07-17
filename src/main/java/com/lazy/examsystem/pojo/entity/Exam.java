package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.ExamStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exam")
public class Exam {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String description;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer duration;
    private ExamStatus status;
    private Long courseId;
    /**
     * 创建者，指向 account.id
     */
    private Long creatorId;
    /**
     * 冗余，创建者所属机构
     */
    private Long institutionId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
