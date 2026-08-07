package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.ExamPaperDto;
import com.lazy.examsystem.pojo.dto.filter.ExamPaperFilter;
import com.lazy.examsystem.pojo.entity.ExamPaper;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSummary;
import com.lazy.examsystem.service.questionbase.ExamPaperService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/exam-papers")
public class ExamPaperController {
    private final ExamPaperService examPaperService;

    @PostMapping
    public RestBean<String> createExamPaper(
                                            @RequestBody ExamPaperDto dto) {
        ExamPaper examPaper = new ExamPaper();
        BeanUtils.copyProperties(dto, examPaper);
        examPaper.setCreatorId(CurrentUserUtils.getCurrentUser().getAccountId());
        examPaperService.insertExamPaper(examPaper);
        return RestBean.success();
    }

    @PutMapping("/{examPaperId}")
    public RestBean<String> updateExamPaper(
                                            @PathVariable Long examPaperId,
                                            @RequestBody ExamPaperDto dto) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        ExamPaper examPaper = new ExamPaper();
        examPaper.setId(examPaperId);
        BeanUtils.copyProperties(dto, examPaper);
        examPaperService.updateExamPaper(examPaper, user);
        return RestBean.success();
    }

    @DeleteMapping("/{examPaperId}")
    public RestBean<String> deleteExamPaper(@PathVariable Long examPaperId) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        examPaperService.deleteExamPaper(examPaperId, user);
        return RestBean.success();
    }

    @GetMapping("/summary-filter")
    public RestBean<List<ExamPaperSummary>> getExamPaperSummary(ExamPaperFilter examPaperFilter) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        List<ExamPaperSummary> examPaperSummaries = examPaperService.selectVisiblePagesWithFilter(user, examPaperFilter);
        return RestBean.success(examPaperSummaries);
    }

}
