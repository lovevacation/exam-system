package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.ProfileRole;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("account")
public class Account {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String nickname;
    private String avatar;
    private String phone;
    private String email;
    private String password;
    /**
     * 所属机构，指向 institution.id。系统管理员为 null
     */
    private Long institutionId;
    private ProfileRole profileRole;
    private Boolean enabled;
    private Long jwtVersion;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
