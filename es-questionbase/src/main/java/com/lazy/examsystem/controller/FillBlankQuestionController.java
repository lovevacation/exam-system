package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.FillBlankQuestionDto;
import com.lazy.examsystem.pojo.entity.FillBlankQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.FillBlankQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions/fill-blank")
@RequiredArgsConstructor
public class FillBlankQuestionController {

    private final FillBlankQuestionService fillBlankQuestionService;

    @GetMapping
    public RestBean<List<FillBlankQuestion>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(fillBlankQuestionService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<FillBlankQuestion> get(@PathVariable Long id) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(fillBlankQuestionService.getVisible(id, user));
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:create')")
    @PostMapping
    public RestBean<String> create(@RequestBody FillBlankQuestionDto dto) {
        fillBlankQuestionService.insertQuestion(dto, CurrentUserUtils.getCurrentUser().getAccountId());
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:edit_own')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody FillBlankQuestionDto dto) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        fillBlankQuestionService.updateQuestion(id, dto, user);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution') or hasAuthority('question:delete_own')")
    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        fillBlankQuestionService.deleteQuestion(id, user);
        return RestBean.success();
    }
}
