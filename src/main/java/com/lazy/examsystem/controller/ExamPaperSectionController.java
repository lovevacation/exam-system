package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.ExamPaperSectionDto;
import com.lazy.examsystem.pojo.vo.ExamPaperSectionVo;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.ExamPaperSectionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/examPaperSections")
public class ExamPaperSectionController {
    private ExamPaperSectionService examPaperSectionService;
    private AccountService accountService;

    @GetMapping("/{examPaperId}")
    public RestBean<List<ExamPaperSectionVo>> list(@PathVariable Long examPaperId, @RequestAttribute("accountId") Long accountId) {
        return RestBean.success(examPaperSectionService.selectByExamPaperId(examPaperId, accountService.buildCurrentUser(accountId)));
    }

    @DeleteMapping("/{examPaperId}/{id}")
    public RestBean<String> delete(@PathVariable Long id, @PathVariable Long examPaperId, @RequestAttribute("accountId") Long accountId) {
        examPaperSectionService.deleteExamPaperSection(id, examPaperId, accountService.buildCurrentUser(accountId));
        return RestBean.success();
    }

    @PostMapping("/{examPaperId}")
    public RestBean<String> create(@PathVariable Long examPaperId, @RequestBody ExamPaperSectionDto dto, @RequestAttribute("accountId") Long accountId) {
        examPaperSectionService.insertExamPaperSection(dto, examPaperId, accountService.buildCurrentUser(accountId));
        return RestBean.success();
    }

    @PostMapping("/{examPaperId}/{id}")
    public RestBean<String> update(@PathVariable Long examPaperId, @PathVariable Long id, @RequestBody ExamPaperSectionDto dto, @RequestAttribute("accountId") Long accountId) {
        examPaperSectionService.updateExamPaperSection(dto, id, examPaperId, accountService.buildCurrentUser(accountId));
        return RestBean.success();
    }
}
