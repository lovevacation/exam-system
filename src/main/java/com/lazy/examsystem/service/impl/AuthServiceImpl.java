package com.lazy.examsystem.service.impl;

import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.annotations.Param;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private final AccountService accountService;
    private final AuthenticationManager authenticationManager;
    private final JWTUtils jwtUtils;

    @Override
    public String login(@Param("username") String username, @Param("password") String password) {
        {
            Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
            UserDetails userDetails = (UserDetails) authentication.getPrincipal();
            String AuthenticatedUsername = userDetails.getUsername();
            Account account = accountService.lambdaQuery().eq(Account::getUsername, AuthenticatedUsername).one();
            if (account == null) {
                throw new UsernameNotFoundException("账号或密码错误");
            }
            if (Boolean.FALSE.equals(account.getEnabled())) {
                throw new AccountBannedException("账号已被封禁");
            }
            String token = jwtUtils.generateToken(account.getId(), account.getUsername(), account.getRole().name(), account.getJwtVersion());
            jwtUtils.recordAccountStatus(account);
            return token;
        }

    }

    @Override
    public void logout(Long accountId) {
        jwtUtils.increaseJWT(accountId);
    }
}
