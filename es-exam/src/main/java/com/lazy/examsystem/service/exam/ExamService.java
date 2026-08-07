package com.lazy.examsystem.service.exam;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Exam;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface ExamService extends IService<Exam> {
    void insertExam(Exam exam);

    void deleteExam(Long examId, CurrentUser user);

    void updateExam(Exam exam, CurrentUser user);

    //TODO 发布应该附带对象，通过筛选器选中学生
    //void publishExam(Long examId, CurrentUser user);
    Exam selectExam(Long examId);

    //TODO 可能会改成分页过滤器选取
    List<Exam> listVisible(CurrentUser user);
}
