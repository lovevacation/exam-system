package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Course;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

public interface CourseService extends IService<Course> {
    void deleteCourse(Long id, CurrentUser user);
}
