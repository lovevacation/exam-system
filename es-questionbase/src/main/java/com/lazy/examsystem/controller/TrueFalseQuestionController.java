package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.TrueFalseQuestionDto;
import com.lazy.examsystem.pojo.entity.TrueFalseQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.TrueFalseQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/true-false")
@RequiredArgsConstructor
public class TrueFalseQuestionController {

    private final TrueFalseQuestionService trueFalseQuestionService;

    @GetMapping
    public RestBean<List<TrueFalseQuestion>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(trueFalseQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<TrueFalseQuestion> get(@PathVariable Long id
                                           ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(trueFalseQuestionService.getVisible(id, user));
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:create')")
    @PostMapping
    public RestBean<String> create(@RequestBody TrueFalseQuestionDto dto
                                   ) {
        trueFalseQuestionService.insertQuestion(dto, CurrentUserUtils.getCurrentUser().getAccountId());
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:edit_own')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody TrueFalseQuestionDto dto
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        trueFalseQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:delete_own')")
    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        trueFalseQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
