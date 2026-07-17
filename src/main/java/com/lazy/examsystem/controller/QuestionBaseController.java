package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.filter.QuestionFilter;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.QuestionSummary;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.QuestionBaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions")
@RequiredArgsConstructor
public class QuestionBaseController {
    private final QuestionBaseService questionBaseService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<QuestionSummary>> getQuestionPagesWithFilter(@RequestAttribute("accountId") Long accountId, @RequestBody QuestionFilter questionFilter) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(questionBaseService.selectVisiblePagesWithFilter(user, questionFilter));
    }
}
