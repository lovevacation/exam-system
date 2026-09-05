package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.runTime.JWTUser;
import com.lazy.examsystem.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<BaseMapper<Account>, Account> implements AccountService{

    @Override
    public UserDetails loadUserByUsername(String username) {
        Account account = this.lambdaQuery().eq(Account::getUsername, username).one();
        if (account == null) {
            account = this.supportPhoneNumberAndEmail(username);
            if (account == null) {
                throw new UsernameNotFoundException("用户不存在");
            }
        }
        return JWTUser.builder()
                .username(username)
                .password(account.getPassword())
                .jwtVersion(account.getJwtVersion())
                .build();
    }

    private Account supportPhoneNumberAndEmail(String phoneNumberOrEmail) {
        Account account = this.lambdaQuery().eq(Account::getPhone, phoneNumberOrEmail).one();
        if (account == null) {
            account = this.lambdaQuery().eq(Account::getEmail, phoneNumberOrEmail).one();
        }
        return account;
    }
}
