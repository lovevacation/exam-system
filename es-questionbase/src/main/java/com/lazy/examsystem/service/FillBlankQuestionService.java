package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.pojo.dto.FillBlankQuestionDto;
import com.lazy.examsystem.pojo.entity.FillBlankQuestion;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface FillBlankQuestionService extends IService<FillBlankQuestion> {
    void insertQuestion(FillBlankQuestionDto dto, Long creatorId);

    void updateQuestion(Long id, FillBlankQuestionDto dto, CurrentUser user);

    void deleteQuestion(Long id, CurrentUser user);

    List<FillBlankQuestion> listVisible(CurrentUser user);

    default FillBlankQuestion getVisible(Long id, CurrentUser user) {
        FillBlankQuestion entity = this.getById(id);
        if (entity != null) {
            DataPermissionUtils.checkReadPermission(user, entity.getCreatorId(), entity.getInstitutionId(), entity.getVisibility());
        }
        return entity;
    }
}
