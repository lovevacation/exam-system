package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.ExamPaperMapper;
import com.lazy.examsystem.mapper.ExamPaperSectionMapper;
import com.lazy.examsystem.pojo.dto.ExamPaperSectionDto;
import com.lazy.examsystem.pojo.entity.ExamPaper;
import com.lazy.examsystem.pojo.entity.ExamPaperSection;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.pojo.vo.ExamPaperSectionVo;
import com.lazy.examsystem.service.questionbase.ExamPaperSectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ExamPaperSectionServiceImpl extends ServiceImpl<ExamPaperSectionMapper, ExamPaperSection>
        implements ExamPaperSectionService {
    private final ExamPaperMapper examPaperMapper;

    private ExamPaper findPaper(Long examPaperId) {
        ExamPaper paper = examPaperMapper.selectById(examPaperId);
        if (paper == null) throw new IllegalArgsException("试卷不存在");
        return paper;
    }

    @Override
    public void insertExamPaperSection(ExamPaperSectionDto dto, Long examPaperId, CurrentUser user) {
        ExamPaper paper = findPaper(examPaperId);
        ActionPermissionUtils.checkWritePermission(user, paper.getCreatorId(), paper.getInstitutionId());
        ExamPaperSection section = new ExamPaperSection();
        BeanUtils.copyProperties(dto, section);
        section.setExamPaperId(examPaperId);
        this.save(section);
    }

    @Override
    public void deleteExamPaperSection(Long sectionId, Long examPaperId, CurrentUser user) {
        ExamPaper paper = findPaper(examPaperId);
        ActionPermissionUtils.checkWritePermission(user, paper.getCreatorId(), paper.getInstitutionId());
        this.removeById(sectionId);
    }

    @Override
    public void updateExamPaperSection(ExamPaperSectionDto dto, Long sectionId, Long examPaperId, CurrentUser user) {
        ExamPaper paper = findPaper(examPaperId);
        ActionPermissionUtils.checkWritePermission(user, paper.getCreatorId(), paper.getInstitutionId());
        ExamPaperSection section = new ExamPaperSection();
        section.setId(sectionId);
        BeanUtils.copyProperties(dto, section);
        this.updateById(section);
    }

    @Override
    public List<ExamPaperSectionVo> selectByExamPaperId(Long examPaperId, CurrentUser user) {
        ExamPaper paper = findPaper(examPaperId);
        DataPermissionUtils.checkReadPermission(user, paper.getCreatorId(), paper.getInstitutionId(), paper.getVisibility());
        return this.list(new LambdaQueryWrapper<ExamPaperSection>()
                        .eq(ExamPaperSection::getExamPaperId, examPaperId))
                .stream().map(e -> {
                    ExamPaperSectionVo vo = new ExamPaperSectionVo();
                    BeanUtils.copyProperties(e, vo);
                    return vo;
                }).toList();
    }
}
