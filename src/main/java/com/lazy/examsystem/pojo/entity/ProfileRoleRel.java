package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("profile_role_rel")
public class ProfileRoleRel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long profileId;
    private String profileType;
    private Long roleId;
}
