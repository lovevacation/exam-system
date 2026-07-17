package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.ExamMapper;
import com.lazy.examsystem.pojo.entity.Exam;
import com.lazy.examsystem.pojo.enums.ExamStatus;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.ExamService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ExamServiceImpl extends ServiceImpl<ExamMapper, Exam> implements ExamService {

    @Override
    public void insertExam(Exam exam) {
        exam.setStatus(ExamStatus.DRAFT);
        this.save(exam);
    }

    @Override
    public void deleteExam(Long examId, CurrentUser user) {
        Exam existing = this.getById(examId);
        DataPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        this.removeById(examId);
    }

    @Override
    public void updateExam(Exam exam, CurrentUser user) {
        Exam existing = this.getById(exam.getId());
        DataPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        this.updateById(exam);
    }

    @Override
    public Exam selectExam(Long examId) {
        return this.getById(examId);
    }

    @Override
    public List<Exam> listVisible(CurrentUser user) {
        LambdaQueryWrapper<Exam> wrapper = new LambdaQueryWrapper<>();
        switch (user.getRole()) {
            case SYSTEM_ADMIN:
                break;
            case INSTITUTION_ADMIN:
            case TUTOR:
                wrapper.eq(Exam::getInstitutionId, user.getInstitutionId());
                break;
            case LEARNER:
                break;
        }
        return this.list(wrapper);
    }
}
