package com.lazy.examsystem.common.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.service.AccountService;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.dto.AccountDto;
import com.lazy.examsystem.pojo.entity.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {

    private final PasswordEncoder passwordEncoder;

    @Override
    public UserDetails loadUserByUsername(String username) {
        Account account = this.lambdaQuery().eq(Account::getUsername, username).one();
        if (account == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        return User.withUsername(account.getUsername())
                .password(account.getPassword())
                .roles(account.getRole().name())
                .build();
    }

    @Override
    public void updateProfile(Long id, AccountDto dto) {
        Account account = new Account();
        account.setId(id);
        if (dto.getUsername() != null) account.setUsername(dto.getUsername());
        if (dto.getPhone() != null)    account.setPhone(dto.getPhone());
        if (dto.getEmail() != null)    account.setEmail(dto.getEmail());
        if (dto.getPassword() != null) account.setPassword(passwordEncoder.encode(dto.getPassword()));
        // 不设 role / enabled → MyBatis-Plus NOT_NULL 策略跳过它们
        this.updateById(account);
    }
}
