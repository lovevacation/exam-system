package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.service.AccountService;
import com.lazy.examsystem.common.service.AuthService;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.pojo.entity.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
@RequiredArgsConstructor
@ResponseBody
public class AuthController {
     private final AuthService authService;
        @PostMapping("auth/login")
        public RestBean<String> login(@RequestParam("username") String username, @RequestParam("password") String password)
        {
            String token=authService.check(username, password);
            return RestBean.success(token);
        }
}
