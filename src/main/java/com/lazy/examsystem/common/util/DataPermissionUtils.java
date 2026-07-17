package com.lazy.examsystem.common.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.lazy.examsystem.common.exception.PermissionDeniedException;
import com.lazy.examsystem.pojo.enums.Visibility;
import com.lazy.examsystem.pojo.runTime.CurrentUser;


public class DataPermissionUtils {
    public static <T> LambdaQueryWrapper<T> apply(LambdaQueryWrapper<T> wrapper, CurrentUser user, SFunction<T, ?> visibilityField, SFunction<T, ?> creatorField, SFunction<T, ?> institutionField) {
        switch (user.getRole()) {
            case SYSTEM_ADMIN -> {
            }
            case INSTITUTION_ADMIN -> wrapper.and(w -> w
                    .eq(visibilityField, Visibility.PUBLIC)
                    .or()
                    .eq(institutionField, user.getInstitutionId())
            );
            case TUTOR -> wrapper.and(w -> w
                    .eq(visibilityField, Visibility.PUBLIC)
                    .or()
                    .eq(visibilityField, Visibility.INSTITUTION)
                    .eq(institutionField, user.getInstitutionId())
                    .or()
                    .eq(visibilityField, Visibility.TEACHER_ONLY)
                    .eq(institutionField, user.getInstitutionId())
                    .or()
                    .eq(visibilityField, Visibility.PRIVATE)
                    .eq(creatorField, user.getAccountId())
            );
            case LEARNER -> wrapper.and(w -> w
                    .eq(visibilityField, Visibility.PUBLIC)
                    .or()
                    .eq(visibilityField, Visibility.INSTITUTION)
                    .eq(institutionField, user.getInstitutionId())
                    .or()
                    .eq(visibilityField, Visibility.PRIVATE)
                    .eq(creatorField, user.getAccountId())
            );
        }
        return wrapper;
    }

    /**
     * 校验写权限（修改/删除）。
     * <pre>
     *   SYSTEM_ADMIN      — 通过
     *   INSTITUTION_ADMIN — 同机构通过
     *   TUTOR             — 自己是创建者通过
     *   LEARNER           — 拒绝
     * </pre>
     */
    public static void checkWritePermission(CurrentUser user, Long entityCreatorId, Long entityInstitutionId) {
        switch (user.getRole()) {
            case SYSTEM_ADMIN:
                return;
            case INSTITUTION_ADMIN:
                if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())) {
                    return;
                }
                break;
            case TUTOR:
                if (entityCreatorId != null && entityCreatorId.equals(user.getAccountId())) {
                    return;
                }
                break;
            default:
                break;
        }
        throw new PermissionDeniedException("无权操作，仅创建者或管理员可修改");
    }

    /**
     * 校验读权限（单条查询）。规则与 list 的 visibility 过滤一致。
     */
    public static void checkReadPermission(CurrentUser user, Long entityCreatorId,
                                           Long entityInstitutionId, Visibility entityVisibility) {
        switch (user.getRole()) {
            case SYSTEM_ADMIN:
                return;
            case INSTITUTION_ADMIN:
                if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())) {
                    return;
                }
                if (entityVisibility == Visibility.PUBLIC) {
                    return;
                }
                break;
            case TUTOR:
                if (entityVisibility == Visibility.PUBLIC) {
                    return;
                }
                if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())
                        && entityVisibility != Visibility.PRIVATE) {
                    return;
                }
                if (entityCreatorId != null && entityCreatorId.equals(user.getAccountId())
                        && entityVisibility == Visibility.PRIVATE) {
                    return;
                }
                break;
            case LEARNER:
                if (entityVisibility == Visibility.PUBLIC) {
                    return;
                }
                if (entityInstitutionId != null && entityInstitutionId.equals(user.getInstitutionId())
                        && entityVisibility == Visibility.INSTITUTION) {
                    return;
                }
                break;
            default:
                break;
        }
        throw new PermissionDeniedException("无权查看");
    }
}
