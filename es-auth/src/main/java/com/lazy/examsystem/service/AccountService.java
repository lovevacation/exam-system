package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Account;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

public interface AccountService extends UserDetailsService, IService<Account> {

    UserDetails loadUserByUsername(String username);

}
