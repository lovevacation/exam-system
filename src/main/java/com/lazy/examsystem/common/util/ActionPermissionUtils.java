package com.lazy.examsystem.common.util;

import com.lazy.examsystem.common.exception.PermissionDeniedException;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

/**
 * 操作权限——管"能不能调这个方法"。
 */
public class ActionPermissionUtils {

    /** 资源写权限 — 创建者本人 OR 管理员 */
    public static void checkWritePermission(CurrentUser user, Long entityCreatorId, Long entityInstitutionId) {
        if (user.hasPermission("data:write_all")) return;
        if (user.hasPermission("data:write_institution")
                && entityInstitutionId != null
                && entityInstitutionId.equals(user.getInstitutionId())) return;
        if (entityCreatorId != null && entityCreatorId.equals(user.getAccountId())) return;
        throw new PermissionDeniedException("无权操作，仅创建者或管理员可修改");
    }

    /** Profile 写权限 — 资料本人 OR 管理员 */
    public static void checkProfileWritePermission(CurrentUser user, Long profileOwnerAccountId, Long institutionId) {
        if (user.hasPermission("data:write_all")) return;
        if (user.hasPermission("data:write_institution")
                && institutionId != null
                && institutionId.equals(user.getInstitutionId())) return;
        if (profileOwnerAccountId != null && profileOwnerAccountId.equals(user.getAccountId())) return;
        throw new PermissionDeniedException("无权修改他人资料");
    }
}
