package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/login")
    public RestBean<String> login(@RequestParam String username,
                                  @RequestParam String password) {
        String token = authService.login(username, password);
        return RestBean.success(token);
    }

    @PostMapping("/logout")
    public RestBean<String> logout(@RequestAttribute("accountId") Long accountId) {
        authService.logout(accountId);
        return RestBean.success();
    }
}
