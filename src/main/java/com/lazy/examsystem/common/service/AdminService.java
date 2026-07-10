package com.lazy.examsystem.common.service;

import com.lazy.examsystem.pojo.enums.Role;

import java.util.List;

public interface AdminService {
    boolean updateRole(Long id, Role role);
    boolean banAccount(Long id);
    boolean unbanAccount(Long id);
    boolean batchBanAccount(List<Long> ids);
}
