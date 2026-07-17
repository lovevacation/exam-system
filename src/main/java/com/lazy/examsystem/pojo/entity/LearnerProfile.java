package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("student")
public class LearnerProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long accountId;
    private Long institutionId;
    private Visibility visibility;
    private String studentNo;
    private String avatar;
    private String bio;
    private String grade;
    private String major;
    private String github;
    private String email;
    private String phone;
    private Integer points;
    private Integer questionCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
