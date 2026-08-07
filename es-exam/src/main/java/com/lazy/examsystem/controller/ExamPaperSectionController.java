package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.ExamPaperSectionDto;
import com.lazy.examsystem.pojo.vo.ExamPaperSectionVo;
import com.lazy.examsystem.service.auth.AccountService;
import com.lazy.examsystem.service.questionbase.ExamPaperSectionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/examPaperSections")
public class ExamPaperSectionController {
    private ExamPaperSectionService examPaperSectionService;
    private AccountService accountService;

    @GetMapping("/{examPaperId}")
    public RestBean<List<ExamPaperSectionVo>> list(@PathVariable Long examPaperId) {
        return RestBean.success(examPaperSectionService.selectByExamPaperId(examPaperId, CurrentUserUtils.getCurrentUser()));
    }

    @DeleteMapping("/{examPaperId}/{id}")
    public RestBean<String> delete(@PathVariable Long id, @PathVariable Long examPaperId) {
        examPaperSectionService.deleteExamPaperSection(id, examPaperId, CurrentUserUtils.getCurrentUser());
        return RestBean.success();
    }

    @PostMapping("/{examPaperId}")
    public RestBean<String> create(@PathVariable Long examPaperId, @RequestBody ExamPaperSectionDto dto) {
        examPaperSectionService.insertExamPaperSection(dto, examPaperId, CurrentUserUtils.getCurrentUser());
        return RestBean.success();
    }

    @PostMapping("/{examPaperId}/{id}")
    public RestBean<String> update(@PathVariable Long examPaperId, @PathVariable Long id, @RequestBody ExamPaperSectionDto dto) {
        examPaperSectionService.updateExamPaperSection(dto, id, examPaperId, CurrentUserUtils.getCurrentUser());
        return RestBean.success();
    }
}
