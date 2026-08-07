package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.ChoiceQuestionKpMapper;
import com.lazy.examsystem.mapper.ChoiceQuestionMapper;
import com.lazy.examsystem.pojo.dto.ChoiceQuestionDto;
import com.lazy.examsystem.pojo.entity.ChoiceQuestion;
import com.lazy.examsystem.pojo.entity.ChoiceQuestionKp;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.ChoiceQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ChoiceQuestionServiceImpl extends ServiceImpl<ChoiceQuestionMapper, ChoiceQuestion>
        implements ChoiceQuestionService {

    private final ChoiceQuestionKpMapper kpMapper;

    @Override
    @Transactional
    public void insertQuestion(ChoiceQuestionDto dto, Long creatorId) {
        ChoiceQuestion q = new ChoiceQuestion();
        BeanUtils.copyProperties(dto, q);
        q.setCreatorId(creatorId);
        q.setIsDeleted(false);
        this.save(q);
        saveKpRels(q.getId(), dto.getKpIds());
    }

    @Override
    @Transactional
    public void updateQuestion(Long id, ChoiceQuestionDto dto, CurrentUser user) {
        ChoiceQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        ChoiceQuestion q = new ChoiceQuestion();
        q.setId(id);
        BeanUtils.copyProperties(dto, q);
        this.updateById(q);
        if (dto.getKpIds() != null) {
            replaceKpRels(id, dto.getKpIds());
        }
    }

    @Override
    public void deleteQuestion(Long id, CurrentUser user) {
        ChoiceQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        ChoiceQuestion q = new ChoiceQuestion();
        q.setId(id);
        q.setIsDeleted(true);
        this.updateById(q);
    }

    private void saveKpRels(Long questionId, java.util.List<Long> kpIds) {
        if (kpIds == null) return;
        for (Long kpId : kpIds) {
            ChoiceQuestionKp rel = new ChoiceQuestionKp();
            rel.setChoiceQuestionId(questionId);
            rel.setKnowledgePointId(kpId);
            kpMapper.insert(rel);
        }
    }

    @Override
    public List<ChoiceQuestion> listVisible(CurrentUser user) {
        LambdaQueryWrapper<ChoiceQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChoiceQuestion::getIsDeleted, false);
        return this.list(DataPermissionUtils.apply(wrapper, user,
                ChoiceQuestion::getVisibility,
                ChoiceQuestion::getCreatorId,
                ChoiceQuestion::getInstitutionId));
    }

    private void replaceKpRels(Long questionId, java.util.List<Long> kpIds) {
        kpMapper.delete(new LambdaQueryWrapper<ChoiceQuestionKp>()
                .eq(ChoiceQuestionKp::getChoiceQuestionId, questionId));
        saveKpRels(questionId, kpIds);
    }
}
