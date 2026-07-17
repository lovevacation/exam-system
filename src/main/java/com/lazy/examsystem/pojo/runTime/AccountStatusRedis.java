package com.lazy.examsystem.pojo.runTime;

import com.lazy.examsystem.pojo.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccountStatusRedis {
    String username;
    Long jwtVersion;
    Role role;
    Boolean enabled;
    Long institutionId;
}
