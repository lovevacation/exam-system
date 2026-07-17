package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.ShortAnswerQuestionDto;
import com.lazy.examsystem.pojo.entity.ShortAnswerQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.ShortAnswerQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/short-answer")
@RequiredArgsConstructor
public class ShortAnswerQuestionController {

    private final ShortAnswerQuestionService shortAnswerQuestionService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<ShortAnswerQuestion>> list(@RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(shortAnswerQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<ShortAnswerQuestion> get(@PathVariable Long id,
                                             @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(shortAnswerQuestionService.getVisible(id, user));
    }

    @PostMapping
    public RestBean<String> create(@RequestBody ShortAnswerQuestionDto dto,
                                   @RequestAttribute("accountId") Long creatorId) {
        shortAnswerQuestionService.insertQuestion(dto, creatorId);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody ShortAnswerQuestionDto dto,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        shortAnswerQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        shortAnswerQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
