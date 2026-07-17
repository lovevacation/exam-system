package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.pojo.dto.TrueFalseQuestionDto;
import com.lazy.examsystem.pojo.entity.TrueFalseQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface TrueFalseQuestionService extends IService<TrueFalseQuestion> {
    void insertQuestion(TrueFalseQuestionDto dto, Long creatorId);

    void updateQuestion(Long id, TrueFalseQuestionDto dto, CurrentUser user);

    void deleteQuestion(Long id, CurrentUser user);

    List<TrueFalseQuestion> listVisible(CurrentUser user);

    default TrueFalseQuestion getVisible(Long id, CurrentUser user) {
        TrueFalseQuestion entity = this.getById(id);
        if (entity != null) {
            DataPermissionUtils.checkReadPermission(user, entity.getCreatorId(), entity.getInstitutionId(), entity.getVisibility());
        }
        return entity;
    }
}
