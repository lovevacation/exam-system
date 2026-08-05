package com.lazy.examsystem.pojo.runTime;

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
    Long profileId;
    Boolean enabled;
    Long institutionId;
}
