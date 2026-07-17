package com.lazy.examsystem.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lazy.examsystem.pojo.dto.filter.QuestionFilter;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.QuestionSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface QuestionSummaryMapper {
    IPage<QuestionSummary> pageFiltered(Page<QuestionSummary> page,
                                        @Param("filter") QuestionFilter filter,
                                        @Param("currentUser") CurrentUser currentUser);
}
