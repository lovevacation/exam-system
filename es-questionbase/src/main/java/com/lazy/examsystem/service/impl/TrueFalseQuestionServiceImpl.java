package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.TrueFalseQuestionKpMapper;
import com.lazy.examsystem.mapper.TrueFalseQuestionMapper;
import com.lazy.examsystem.pojo.dto.TrueFalseQuestionDto;
import com.lazy.examsystem.pojo.entity.TrueFalseQuestion;
import com.lazy.examsystem.pojo.entity.TrueFalseQuestionKp;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.TrueFalseQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TrueFalseQuestionServiceImpl extends ServiceImpl<TrueFalseQuestionMapper, TrueFalseQuestion>
        implements TrueFalseQuestionService {

    private final TrueFalseQuestionKpMapper kpMapper;

    @Override
    @Transactional
    public void insertQuestion(TrueFalseQuestionDto dto, Long creatorId) {
        TrueFalseQuestion q = new TrueFalseQuestion();
        BeanUtils.copyProperties(dto, q);
        q.setCreatorId(creatorId);
        q.setIsDeleted(false);
        this.save(q);
        saveKpRels(q.getId(), dto.getKpIds());
    }

    @Override
    @Transactional
    public void updateQuestion(Long id, TrueFalseQuestionDto dto, CurrentUser user) {
        TrueFalseQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        TrueFalseQuestion q = new TrueFalseQuestion();
        q.setId(id);
        BeanUtils.copyProperties(dto, q);
        this.updateById(q);
        if (dto.getKpIds() != null) {
            replaceKpRels(id, dto.getKpIds());
        }
    }

    @Override
    public void deleteQuestion(Long id, CurrentUser user) {
        TrueFalseQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        TrueFalseQuestion q = new TrueFalseQuestion();
        q.setId(id);
        q.setIsDeleted(true);
        this.updateById(q);
    }

    private void saveKpRels(Long questionId, java.util.List<Long> kpIds) {
        if (kpIds == null) return;
        for (Long kpId : kpIds) {
            TrueFalseQuestionKp rel = new TrueFalseQuestionKp();
            rel.setTrueFalseQuestionId(questionId);
            rel.setKnowledgePointId(kpId);
            kpMapper.insert(rel);
        }
    }

    @Override
    public List<TrueFalseQuestion> listVisible(CurrentUser user) {
        LambdaQueryWrapper<TrueFalseQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(TrueFalseQuestion::getIsDeleted, false);
        return this.list(DataPermissionUtils.apply(wrapper, user,
                TrueFalseQuestion::getVisibility,
                TrueFalseQuestion::getCreatorId,
                TrueFalseQuestion::getInstitutionId));
    }

    private void replaceKpRels(Long questionId, java.util.List<Long> kpIds) {
        kpMapper.delete(new LambdaQueryWrapper<TrueFalseQuestionKp>()
                .eq(TrueFalseQuestionKp::getTrueFalseQuestionId, questionId));
        saveKpRels(questionId, kpIds);
    }
}
