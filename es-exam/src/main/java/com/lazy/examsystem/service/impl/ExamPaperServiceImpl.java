package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.ExamPaperMapper;
import com.lazy.examsystem.pojo.dto.filter.ExamPaperFilter;
import com.lazy.examsystem.pojo.entity.ExamPaper;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSummary;
import com.lazy.examsystem.service.questionbase.ExamPaperService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExamPaperServiceImpl extends ServiceImpl<ExamPaperMapper, ExamPaper> implements ExamPaperService {
    private final ExamPaperMapper examPaperMapper;

    @Override
    public void insertExamPaper(ExamPaper examPaper) {
        this.save(examPaper);
    }

    @Override
    public void updateExamPaper(ExamPaper examPaper, CurrentUser user) {
        ExamPaper existing = this.getById(examPaper.getId());
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        this.updateById(examPaper);
    }

    @Override
    public void deleteExamPaper(Long examPaperId, CurrentUser user) {
        ExamPaper existing = this.getById(examPaperId);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        this.removeById(examPaperId);
    }

    @Override
    public List<ExamPaper> selectExamPaperByExamId(Long examId) {
        return this.list(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ExamPaper>()
                        .eq(ExamPaper::getExamId, examId)
        );
    }

    @Override
    public void deleteExamPaperByExamId(Long examId, CurrentUser user) {
        LambdaQueryWrapper<ExamPaper> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExamPaper::getExamId, examId);
        DataPermissionUtils.apply(wrapper, user,
                ExamPaper::getVisibility,
                ExamPaper::getCreatorId,
                ExamPaper::getInstitutionId);
        this.remove(wrapper);
    }

    @Override
    public List<ExamPaper> listVisible(CurrentUser user) {
        LambdaQueryWrapper<ExamPaper> wrapper = new LambdaQueryWrapper<>();
        return this.list(DataPermissionUtils.apply(wrapper, user,
                ExamPaper::getVisibility,
                ExamPaper::getCreatorId,
                ExamPaper::getInstitutionId));
    }

    public List<ExamPaperSummary> selectVisiblePagesWithFilter(CurrentUser user, ExamPaperFilter examPaperFilter) {
        Page<ExamPaperSummary> page = new Page<>();
        examPaperMapper.pageFiltered(page, user, examPaperFilter);
        return page.getRecords();
    }

    public List<ExamPaperSummary> selectVisiblePages(CurrentUser user) {
        LambdaQueryWrapper<ExamPaper> wrapper = new LambdaQueryWrapper<>();
        Page<ExamPaper> page = new Page<>();
        examPaperMapper.selectPage(page, DataPermissionUtils.apply(wrapper, user,
                ExamPaper::getVisibility,
                ExamPaper::getCreatorId,
                ExamPaper::getInstitutionId));
        List<ExamPaperSummary> examPaperSummaries = new ArrayList<>();
        for (ExamPaper examPaper : page.getRecords()) {
            ExamPaperSummary examPaperSummary = new ExamPaperSummary();
            BeanUtils.copyProperties(examPaper, examPaperSummary);
            examPaperSummaries.add(examPaperSummary);
        }
        return examPaperSummaries;
    }
}
