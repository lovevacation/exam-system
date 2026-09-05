package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.ProfileRole;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 身份卡（只管权限）。
 * 一个账号可绑定多张卡（切换身份用），identity_no 是学号还是工号由 role 区分。
 */
@Data
@TableName("profile")
public class Profile {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属账号，指向 account.id */
    private Long accountId;
    /** 所属机构，指向 institution.id */
    private Long institutionId;
    /** 学号或工号 */
    private String identityNo;
    /** 身份类型 TUTOR-工号 LEARNER-学号 */
    private ProfileRole role;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
