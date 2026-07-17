package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.Visibility;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 教师/导师的个人档案（resume/profile）。
 * 与 Account 是 1:1 关系——Account 负责登录认证，这里放专业履历。
 */
@Data
@TableName("teacher")
public class TutorProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long accountId;
    /**
     * 所属机构，指向 institution.id
     */
    private Long institutionId;
    private String teacherNo;
    private String name;
    private String avatar;
    private String title;
    private String bio;
    private String subjects;
    private String email;
    private String phone;
    private String website;
    private String github;
    private Visibility visibility;
    private Integer questionCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
