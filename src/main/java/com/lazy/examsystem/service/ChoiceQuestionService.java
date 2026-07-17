package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.pojo.dto.ChoiceQuestionDto;
import com.lazy.examsystem.pojo.entity.ChoiceQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface ChoiceQuestionService extends IService<ChoiceQuestion> {
    void insertQuestion(ChoiceQuestionDto dto, Long creatorId);

    void updateQuestion(Long id, ChoiceQuestionDto dto, CurrentUser user);

    void deleteQuestion(Long id, CurrentUser user);

    List<ChoiceQuestion> listVisible(CurrentUser user);

    default ChoiceQuestion getVisible(Long id, CurrentUser user) {
        ChoiceQuestion entity = this.getById(id);
        if (entity != null) {
            DataPermissionUtils.checkReadPermission(user, entity.getCreatorId(), entity.getInstitutionId(), entity.getVisibility());
        }
        return entity;
    }
}
