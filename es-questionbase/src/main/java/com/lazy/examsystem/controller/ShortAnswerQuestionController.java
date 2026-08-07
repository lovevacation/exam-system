package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.ShortAnswerQuestionDto;
import com.lazy.examsystem.pojo.entity.ShortAnswerQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.ShortAnswerQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/short-answer")
@RequiredArgsConstructor
public class ShortAnswerQuestionController {

    private final ShortAnswerQuestionService shortAnswerQuestionService;

    @GetMapping
    public RestBean<List<ShortAnswerQuestion>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(shortAnswerQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<ShortAnswerQuestion> get(@PathVariable Long id
                                             ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(shortAnswerQuestionService.getVisible(id, user));
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:create')")
    @PostMapping
    public RestBean<String> create(@RequestBody ShortAnswerQuestionDto dto
                                   ) {
        shortAnswerQuestionService.insertQuestion(dto, CurrentUserUtils.getCurrentUser().getAccountId());
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:edit_own')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody ShortAnswerQuestionDto dto
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        shortAnswerQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:delete_own')")
    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        shortAnswerQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
