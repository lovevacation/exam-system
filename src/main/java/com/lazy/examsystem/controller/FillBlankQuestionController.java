package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.FillBlankQuestionDto;
import com.lazy.examsystem.pojo.entity.FillBlankQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.FillBlankQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/fill-blank")
@RequiredArgsConstructor
public class FillBlankQuestionController {

    private final FillBlankQuestionService fillBlankQuestionService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<FillBlankQuestion>> list(@RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(fillBlankQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<FillBlankQuestion> get(@PathVariable Long id,
                                           @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(fillBlankQuestionService.getVisible(id, user));
    }

    @PostMapping
    public RestBean<String> create(@RequestBody FillBlankQuestionDto dto,
                                   @RequestAttribute("accountId") Long creatorId) {
        fillBlankQuestionService.insertQuestion(dto, creatorId);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody FillBlankQuestionDto dto,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        fillBlankQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        fillBlankQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
