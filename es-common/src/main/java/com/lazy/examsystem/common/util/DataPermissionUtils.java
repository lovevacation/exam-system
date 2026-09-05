package com.lazy.examsystem.common.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.lazy.examsystem.common.exception.PermissionDeniedException;
import com.lazy.examsystem.pojo.enums.Visibility;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

/**
 * 数据可见性——管"能不能看到这条记录"。
 */
public class DataPermissionUtils {

    /**
     * 拼 WHERE 条件，按 visibility + institution + creator 过滤。
     */
    public static <T> LambdaQueryWrapper<T> apply(LambdaQueryWrapper<T> wrapper, CurrentUser user,
            SFunction<T, ?> visibilityField, SFunction<T, ?> creatorField, SFunction<T, ?> institutionField) {
        if (user.hasPermission("data:view_all")) {
            return wrapper;
        }
        if (user.hasPermission("data:view_institution")) {
            return wrapper.and(w -> w
                    .eq(institutionField, user.getInstitutionId())
                    .or().eq(visibilityField, Visibility.PUBLIC));
        }
        return wrapper.and(w -> w
                .eq(visibilityField, Visibility.PUBLIC)
                .or().eq(visibilityField, Visibility.INSTITUTION)
                .eq(institutionField, user.getInstitutionId())
                .or().eq(visibilityField, Visibility.TEACHER_ONLY)
                .eq(institutionField, user.getInstitutionId())
                .or().eq(visibilityField, Visibility.PRIVATE)
                .eq(creatorField, user.getAccountId()));
    }

    /**
     * 校验单条读权限。
     */
    public static void checkReadPermission(CurrentUser user, Long entityCreatorId,
            Long entityInstitutionId, Visibility entityVisibility) {
        if (user.hasPermission("data:view_all")) return;
        if (user.hasPermission("data:view_institution")) {
            if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())) return;
            if (entityVisibility == Visibility.PUBLIC) return;
        }
        if (entityVisibility == Visibility.PUBLIC) return;
        if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())
                && entityVisibility != Visibility.PRIVATE) return;
        if (entityCreatorId != null && entityCreatorId.equals(user.getAccountId())
                && entityVisibility == Visibility.PRIVATE) return;
        throw new PermissionDeniedException("无权查看");
    }
}
