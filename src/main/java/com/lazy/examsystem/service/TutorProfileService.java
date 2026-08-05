package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface TutorProfileService extends IService<TutorProfile> {
    List<TutorProfile> listVisible(CurrentUser user);
}
