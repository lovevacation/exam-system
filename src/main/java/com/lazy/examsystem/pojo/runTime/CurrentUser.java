package com.lazy.examsystem.pojo.runTime;

import com.lazy.examsystem.pojo.enums.Role;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CurrentUser {
    private Long accountId;
    private Role role;          // TEACHER / STUDENT / ADMIN
    private Long institutionId;   // 机构 ID（将来用）
}
