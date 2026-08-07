package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.AccountDto;
import com.lazy.examsystem.pojo.vo.AccountVo;
import com.lazy.examsystem.service.auth.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/account")
public class AccountController {
    private final AccountService accountService;
    @GetMapping
    public RestBean<AccountVo> getAccountProfile() {
        AccountVo accountVo = new AccountVo();
        BeanUtils.copyProperties(accountService.getById(CurrentUserUtils.getCurrentUser().getAccountId()), accountVo);
        return RestBean.success(accountVo);
    }

    @PatchMapping
    public RestBean<AccountVo> updateAccountProfile(@RequestAttribute("accountId") Long id, @RequestBody AccountDto accountDto) {
        accountService.updateAccount(id, accountDto);
        return RestBean.success();
    }
}
