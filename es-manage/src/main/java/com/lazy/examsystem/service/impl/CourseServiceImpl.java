package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.mapper.CourseMapper;
import com.lazy.examsystem.pojo.entity.Course;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.manage.CourseService;
import org.springframework.stereotype.Service;

@Service
public class CourseServiceImpl extends ServiceImpl<CourseMapper, Course>
        implements CourseService {

    @Override
    public void deleteCourse(Long id, CurrentUser user) {
        Course existing = getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        removeById(id);
    }
}
