package com.lazy.examsystem.pojo.dto;

import lombok.Data;

/**
 * 用户 Profile 传输对象——只含普通信息，不含权限字段（role / enabled）。
 * 调 PUT /api/account/{id} 时用这个，不可能误改权限。
 */
@Data
public class AccountDto {
    private String username;
    private String nickname;
    private String avatar;
    private String phone;
    private String email;
}
