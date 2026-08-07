package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lazy.examsystem.common.constparams.Const;
import com.lazy.examsystem.mapper.QuestionSummaryMapper;
import com.lazy.examsystem.pojo.dto.filter.QuestionFilter;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.QuestionSummary;
import com.lazy.examsystem.service.questionbase.QuestionBaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QuestionBaseServiceImpl implements QuestionBaseService {
    private final QuestionSummaryMapper questionSummaryMapper;

    @Override
    public List<QuestionSummary> selectVisiblePagesWithFilter(CurrentUser currentUser, QuestionFilter filter) {
        Page<QuestionSummary> page = new Page<>(filter.getPageNum(), Math.max(Const.maxPageSize, filter.getPageSize()));
        questionSummaryMapper.pageFiltered(page, filter, currentUser);
        return page.getRecords();
    }
}
