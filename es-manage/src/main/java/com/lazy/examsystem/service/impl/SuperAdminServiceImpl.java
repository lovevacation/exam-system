package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.lazy.examsystem.common.exception.ExceptionAndRollback;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.Role;
import com.lazy.examsystem.service.manage.SuperAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SuperAdminServiceImpl implements SuperAdminService {
    private final AccountMapper accountMapper;
    private final JWTUtils jwtUtils;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateRole(Long id, Role role) {
        UpdateWrapper<Account> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set("role", role).eq("id", id);
        if (accountMapper.update(updateWrapper) <= 0) {
            throw new ExceptionAndRollback("更新角色失败");
        }
        jwtUtils.increaseJWT(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void banAccount(Long id) {
        UpdateWrapper<Account> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set("enabled", 0).eq("id", id);
        if (accountMapper.update(updateWrapper) <= 0) {
            throw new ExceptionAndRollback("封禁账号失败");
        }
        jwtUtils.increaseJWT(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unbanAccount(Long id) {
        UpdateWrapper<Account> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set("enabled", 1).eq("id", id);
        if (accountMapper.update(updateWrapper) <= 0) {
            throw new ExceptionAndRollback("解封账号失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchBanAccount(List<Long> ids) {
        UpdateWrapper<Account> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set("enabled", 0).in("id", ids);
        if (accountMapper.update(updateWrapper) < ids.size()) {
            throw new ExceptionAndRollback("批量封禁账号失败");
        }
        for (Long id : ids) {
            jwtUtils.increaseJWT(id);
        }
    }
}
