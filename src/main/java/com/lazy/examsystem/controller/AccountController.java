package com.lazy.examsystem.controller;

import ch.qos.logback.core.model.Model;
import com.lazy.examsystem.common.service.AccountService;
import com.lazy.examsystem.pojo.entity.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accountService;

}
