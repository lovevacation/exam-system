package com.lazy.examsystem.service;

import com.lazy.examsystem.pojo.dto.filter.QuestionFilter;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.QuestionSummary;

import java.util.List;

public interface QuestionBaseService {
    List<QuestionSummary> selectVisiblePagesWithFilter(CurrentUser currentUser, QuestionFilter filter);
}
