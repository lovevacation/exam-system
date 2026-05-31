package com.lazy.examsystem.common.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.service.AccountService;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountServiceImpl extends ServiceImpl<AccountMapper,Account> implements AccountService {
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Account account=this.lambdaQuery().eq(Account::getUsername, username).one();
        if(account==null){
            throw new UsernameNotFoundException("用户不存在");
        }
        if(Boolean.FALSE.equals(account.getEnabled())){
            throw new AccountBannedException("用户被禁用");
        }
        return User.withUsername(account.getUsername())
                .password(account.getPassword())
                .roles(account.getRole().name())
                .build();
    }
}
