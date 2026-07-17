package com.lazy.examsystem.service;

import com.lazy.examsystem.pojo.enums.Role;

import java.util.List;

/**
 * 系统管理员（跨机构，全平台权限）。
 * 机构管理员逻辑另建 InstitutionAdminService。
 */
public interface SuperAdminService {
    void updateRole(Long id, Role role);

    void banAccount(Long id);

    void unbanAccount(Long id);

    void batchBanAccount(List<Long> ids);
}
