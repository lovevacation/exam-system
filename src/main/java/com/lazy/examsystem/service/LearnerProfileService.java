package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

import java.util.List;

public interface LearnerProfileService extends IService<LearnerProfile> {
    List<LearnerProfile> listVisible(CurrentUser user);
}
