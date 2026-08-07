package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.ShortAnswerQuestionKpMapper;
import com.lazy.examsystem.mapper.ShortAnswerQuestionMapper;
import com.lazy.examsystem.pojo.dto.ShortAnswerQuestionDto;
import com.lazy.examsystem.pojo.entity.ShortAnswerQuestion;
import com.lazy.examsystem.pojo.entity.ShortAnswerQuestionKp;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.questionbase.ShortAnswerQuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ShortAnswerQuestionServiceImpl extends ServiceImpl<ShortAnswerQuestionMapper, ShortAnswerQuestion>
        implements ShortAnswerQuestionService {

    private final ShortAnswerQuestionKpMapper kpMapper;

    @Override
    @Transactional
    public void insertQuestion(ShortAnswerQuestionDto dto, Long creatorId) {
        ShortAnswerQuestion q = new ShortAnswerQuestion();
        BeanUtils.copyProperties(dto, q);
        q.setCreatorId(creatorId);
        q.setIsDeleted(false);
        this.save(q);
        saveKpRels(q.getId(), dto.getKpIds());
    }

    @Override
    @Transactional
    public void updateQuestion(Long id, ShortAnswerQuestionDto dto, CurrentUser user) {
        ShortAnswerQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        ShortAnswerQuestion q = new ShortAnswerQuestion();
        q.setId(id);
        BeanUtils.copyProperties(dto, q);
        this.updateById(q);
        if (dto.getKpIds() != null) {
            replaceKpRels(id, dto.getKpIds());
        }
    }

    @Override
    public void deleteQuestion(Long id, CurrentUser user) {
        ShortAnswerQuestion existing = this.getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        ShortAnswerQuestion q = new ShortAnswerQuestion();
        q.setId(id);
        q.setIsDeleted(true);
        this.updateById(q);
    }

    private void saveKpRels(Long questionId, java.util.List<Long> kpIds) {
        if (kpIds == null) return;
        for (Long kpId : kpIds) {
            ShortAnswerQuestionKp rel = new ShortAnswerQuestionKp();
            rel.setShortAnswerQuestionId(questionId);
            rel.setKnowledgePointId(kpId);
            kpMapper.insert(rel);
        }
    }

    @Override
    public List<ShortAnswerQuestion> listVisible(CurrentUser user) {
        LambdaQueryWrapper<ShortAnswerQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ShortAnswerQuestion::getIsDeleted, false);
        return this.list(DataPermissionUtils.apply(wrapper, user,
                ShortAnswerQuestion::getVisibility,
                ShortAnswerQuestion::getCreatorId,
                ShortAnswerQuestion::getInstitutionId));
    }

    private void replaceKpRels(Long questionId, java.util.List<Long> kpIds) {
        kpMapper.delete(new LambdaQueryWrapper<ShortAnswerQuestionKp>()
                .eq(ShortAnswerQuestionKp::getShortAnswerQuestionId, questionId));
        saveKpRels(questionId, kpIds);
    }
}
