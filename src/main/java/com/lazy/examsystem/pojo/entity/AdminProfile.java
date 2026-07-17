package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员的个人档案。
 * 与 Account 是 1:1 关系。
 */
@Data
@TableName("admin")
public class AdminProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long accountId;
    private String adminNo;
    private String name;
    private String avatar;
    private String email;
    private String phone;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
