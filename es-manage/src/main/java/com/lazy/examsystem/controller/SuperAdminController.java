package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.AccountDto;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.Role;
import com.lazy.examsystem.pojo.vo.AccountVo;
import com.lazy.examsystem.service.auth.AccountService;
import com.lazy.examsystem.service.manage.SuperAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户资源 REST 接口。
 * <pre>
 *   Profile  — PUT  /api/account/{id}  不涉及权限，不踢人
 *   Permission — POST /api/account/{id}/ban  等  改权限，必踢人
 * </pre>
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
public class SuperAdminController {
    private final SuperAdminService superAdminService;
    private final AccountService accountService;
    // ── 查询 ──
    @GetMapping
    public RestBean<List<AccountVo>> list() {
        List<AccountVo> accountVos = new ArrayList<>();
        for (Account account : accountService.list()) {
            AccountVo accountVo = new AccountVo();
            BeanUtils.copyProperties(account, accountVo);
            accountVos.add(accountVo);
        }
        return RestBean.success(accountVos);
    }

    @GetMapping("/{id}")
    public RestBean<AccountVo> get(@PathVariable Long id) {
        AccountVo accountVo = new AccountVo();
        BeanUtils.copyProperties(accountService.getById(id), accountVo);
        return RestBean.success(accountVo);
    }

    // ── Profile（不涉及权限，不踢人）──

    @PutMapping("/{id}")
    public RestBean<String> updateAccount(@PathVariable Long id,
                                          @RequestBody AccountDto dto) {
        accountService.updateAccount(id, dto);
        return RestBean.success();
    }

    // ── 权限操作（每个必调 increaseJWT 踢人）──

    @PostMapping("/{id}/ban")
    public RestBean<String> ban(@PathVariable Long id) {
        superAdminService.banAccount(id);
        return RestBean.success();
    }

    @PostMapping("/{id}/unban")
    public RestBean<String> unban(@PathVariable Long id) {
        superAdminService.unbanAccount(id);
        return RestBean.success();
    }

    @PutMapping("/{id}/role")
    public RestBean<String> updateRole(@PathVariable Long id,
                                       @RequestBody Role role) {
        superAdminService.updateRole(id, role);
        return RestBean.success();
    }
}
