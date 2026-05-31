package com.lazy.examsystem.pojo.dto;

import com.lazy.examsystem.pojo.enums.Role;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AccountStatusRedis {
    Long jwtVersion;
    Role role;
    Boolean isEnabled;
}
