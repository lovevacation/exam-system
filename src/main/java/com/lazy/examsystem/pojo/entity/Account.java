package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.Role;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("account")
public class Account {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String phone;
    private String email;
    private String password;
    private Role role;
    private Boolean enabled;
    private Long jwtVersion;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
