package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.ChoiceQuestionDto;
import com.lazy.examsystem.pojo.entity.ChoiceQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.ChoiceQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/choice")
@RequiredArgsConstructor
public class ChoiceQuestionController {

    private final ChoiceQuestionService choiceQuestionService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<ChoiceQuestion>> list(@RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(choiceQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<ChoiceQuestion> get(@PathVariable Long id,
                                        @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        return RestBean.success(choiceQuestionService.getVisible(id, user));
    }

    @PostMapping
    public RestBean<String> create(@RequestBody ChoiceQuestionDto dto,
                                   @RequestAttribute("accountId") Long creatorId) {
        choiceQuestionService.insertQuestion(dto, creatorId);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody ChoiceQuestionDto dto,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        choiceQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        choiceQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
