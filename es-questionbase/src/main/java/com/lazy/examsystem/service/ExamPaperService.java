package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.dto.filter.ExamPaperFilter;
import com.lazy.examsystem.pojo.entity.ExamPaper;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSummary;

import java.util.List;

public interface ExamPaperService extends IService<ExamPaper> {
    void insertExamPaper(ExamPaper examPaper);

    void updateExamPaper(ExamPaper examPaper, CurrentUser user);

    void deleteExamPaper(Long examPaperId, CurrentUser user);

    List<ExamPaper> selectExamPaperByExamId(Long examId);

    void deleteExamPaperByExamId(Long examId, CurrentUser user);

    List<ExamPaper> listVisible(CurrentUser user);

    List<ExamPaperSummary> selectVisiblePagesWithFilter(CurrentUser user, ExamPaperFilter examPaperFilter);

    List<ExamPaperSummary> selectVisiblePages(CurrentUser user);
}

