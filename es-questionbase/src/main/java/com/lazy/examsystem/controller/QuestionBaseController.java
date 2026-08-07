package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.filter.QuestionFilter;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.QuestionSummary;
import com.lazy.examsystem.service.questionbase.QuestionBaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/questions")
@RequiredArgsConstructor
public class QuestionBaseController {
    private final QuestionBaseService questionBaseService;

    @GetMapping
    public RestBean<List<QuestionSummary>> getQuestionPagesWithFilter(@RequestBody QuestionFilter questionFilter) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(questionBaseService.selectVisiblePagesWithFilter(user, questionFilter));
    }
}
