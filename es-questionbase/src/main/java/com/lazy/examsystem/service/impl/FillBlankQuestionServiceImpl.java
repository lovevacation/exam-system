package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.FillBlankQuestionKpMapper;
import com.lazy.examsystem.mapper.FillBlankQuestionMapper;
import com.lazy.examsystem.pojo.dto.FillBlankQuestionDto;
import com.lazy.examsystem.pojo.entity.FillBlankQuestion;
import com.lazy.examsystem.pojo.entity.FillBlankQuestionKp;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.FillBlankQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FillBlankQuestionServiceImpl extends ServiceImpl<FillBlankQuestionMapper, FillBlankQuestion>
        implements FillBlankQuestionService {

    private final FillBlankQuestionKpMapper kpMapper;

    @Override
    @Transactional
    public void insertQuestion(FillBlankQuestionDto dto, Long creatorId) {
        FillBlankQuestion q = new FillBlankQuestion();
        BeanUtils.copyProperties(dto, q);
        q.setCreatorId(creatorId);
        q.setIsDeleted(false);
        this.save(q);
        saveKpRels(q.getId(), dto.getKpIds());
    }

    @Override
    @Transactional
    public void updateQuestion(Long id, FillBlankQuestionDto dto, CurrentUser user) {
        FillBlankQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        FillBlankQuestion q = new FillBlankQuestion();
        q.setId(id);
        BeanUtils.copyProperties(dto, q);
        this.updateById(q);
        if (dto.getKpIds() != null) {
            replaceKpRels(id, dto.getKpIds());
        }
    }

    @Override
    public void deleteQuestion(Long id, CurrentUser user) {
        FillBlankQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        FillBlankQuestion q = new FillBlankQuestion();
        q.setId(id);
        q.setIsDeleted(true);
        this.updateById(q);
    }

    private void saveKpRels(Long questionId, java.util.List<Long> kpIds) {
        if (kpIds == null) return;
        for (Long kpId : kpIds) {
            FillBlankQuestionKp rel = new FillBlankQuestionKp();
            rel.setFillBlankQuestionId(questionId);
            rel.setKnowledgePointId(kpId);
            kpMapper.insert(rel);
        }
    }

    @Override
    public List<FillBlankQuestion> listVisible(CurrentUser user) {
        LambdaQueryWrapper<FillBlankQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FillBlankQuestion::getIsDeleted, false);
        return this.list(DataPermissionUtils.apply(wrapper, user,
                FillBlankQuestion::getVisibility,
                FillBlankQuestion::getCreatorId,
                FillBlankQuestion::getInstitutionId));
    }

    private void replaceKpRels(Long questionId, java.util.List<Long> kpIds) {
        kpMapper.delete(new LambdaQueryWrapper<FillBlankQuestionKp>()
                .eq(FillBlankQuestionKp::getFillBlankQuestionId, questionId));
        saveKpRels(questionId, kpIds);
    }
}
