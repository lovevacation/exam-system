package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Profile;
import com.lazy.examsystem.pojo.runTime.ProfileStatus;

public interface ProfileService extends IService<Profile> {
    ProfileStatus buildProfileStatus(Long accountId, Long profileId);
}
