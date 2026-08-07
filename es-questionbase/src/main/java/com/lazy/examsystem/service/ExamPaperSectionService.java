package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.dto.ExamPaperSectionDto;
import com.lazy.examsystem.pojo.entity.ExamPaperSection;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSectionVo;

import java.util.List;

/**
 * Section 不独立做权限校验——先校验父级 ExamPaper 的权限，再调这里。
 */
public interface ExamPaperSectionService extends IService<ExamPaperSection> {
    void insertExamPaperSection(ExamPaperSectionDto dto, Long examPaperId, CurrentUser currentUser);

    void deleteExamPaperSection(Long examPaperSectionId, Long examPaperId, CurrentUser currentUser);

    void updateExamPaperSection(ExamPaperSectionDto dto, Long sectionId, Long examPaperId, CurrentUser currentUser);

    List<ExamPaperSectionVo> selectByExamPaperId(Long examPaperId, CurrentUser currentUser);
}
