package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.ChoiceQuestionDto;
import com.lazy.examsystem.pojo.entity.ChoiceQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.ChoiceQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/choice")
@RequiredArgsConstructor
public class ChoiceQuestionController {

    private final ChoiceQuestionService choiceQuestionService;

    @GetMapping
    public RestBean<List<ChoiceQuestion>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(choiceQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<ChoiceQuestion> get(@PathVariable Long id
                                        ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(choiceQuestionService.getVisible(id, user));
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:create')")
    @PostMapping
    public RestBean<String> create(	@RequestBody ChoiceQuestionDto dto
                                   ) {
        choiceQuestionService.insertQuestion(dto, CurrentUserUtils.getCurrentUser().getAccountId());
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:edit_own')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   	@RequestBody ChoiceQuestionDto dto
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        choiceQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:delete_own')")
    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id
                                   ) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        choiceQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
