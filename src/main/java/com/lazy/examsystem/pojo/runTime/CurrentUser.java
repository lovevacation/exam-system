package com.lazy.examsystem.pojo.runTime;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class CurrentUser {
    private Long accountId;
    private Long profileId;
    private Long institutionId;
    private List<String> permissions;

    public boolean hasPermission(String code) {
        return permissions != null && permissions.contains(code);
    }
}
