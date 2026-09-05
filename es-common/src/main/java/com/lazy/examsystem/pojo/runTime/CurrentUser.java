package com.lazy.examsystem.pojo.runTime;

import com.lazy.examsystem.pojo.enums.ProfileRole;
import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class CurrentUser{
    private Long accountId;
    private Long profileId;
    private Long institutionId;
    private List<String> permissions;
    private ProfileRole profileRole;
    private Long jwtVersion;
    public boolean hasPermission(String code) {
        return permissions != null && permissions.contains(code);
    }
}
