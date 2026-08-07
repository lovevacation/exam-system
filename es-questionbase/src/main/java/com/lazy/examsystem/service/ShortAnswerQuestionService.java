package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.pojo.dto.ShortAnswerQuestionDto;
import com.lazy.examsystem.pojo.entity.ShortAnswerQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface ShortAnswerQuestionService extends IService<ShortAnswerQuestion> {
    void insertQuestion(ShortAnswerQuestionDto dto, Long creatorId);

    void updateQuestion(Long id, ShortAnswerQuestionDto dto, CurrentUser user);

    void deleteQuestion(Long id, CurrentUser user);

    List<ShortAnswerQuestion> listVisible(CurrentUser user);

    default ShortAnswerQuestion getVisible(Long id, CurrentUser user) {
        ShortAnswerQuestion entity = this.getById(id);
        if (entity != null) {
            DataPermissionUtils.checkReadPermission(user, entity.getCreatorId(), entity.getInstitutionId(), entity.getVisibility());
        }
        return entity;
    }
}
