package com.lazy.examsystem.pojo.vo;

import com.lazy.examsystem.pojo.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AccountVo {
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
