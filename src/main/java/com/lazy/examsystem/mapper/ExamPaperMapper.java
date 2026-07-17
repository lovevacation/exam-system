package com.lazy.examsystem.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lazy.examsystem.pojo.dto.filter.ExamPaperFilter;
import com.lazy.examsystem.pojo.entity.ExamPaper;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExamPaperMapper extends BaseMapper<ExamPaper> {
    IPage<ExamPaperSummary> pageFiltered(Page<ExamPaperSummary> page, @Param("currentUser") CurrentUser currentUser, @Param("filter") ExamPaperFilter filter);
}
