package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.service.AccountService;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.pojo.entity.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
public class AuthController {
    private final AccountService accountService;
    private final JWTUtils jwtUtils;
    private final AuthenticationManager authenticationManager;

    @PostMapping
    public RestBean<String> login(@RequestParam("username") String username, @RequestParam("password") String password) {
        Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        String AuthenticatedUsername = userDetails.getUsername();
        Account account = accountService.lambdaQuery().eq(Account::getUsername, AuthenticatedUsername).one();
        if (account == null) {
            throw new UsernameNotFoundException("账号或密码错误");
        }
        if (Boolean.FALSE.equals(account.getEnabled())) {
            throw new AccountBannedException();
        }
        return null;
        //String token = jwtUtils.generateToken(account.getId(),userDetails);
        //return RestBean.success(token);
    }

}
