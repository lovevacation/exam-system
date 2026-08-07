package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.TutorProfileMapper;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.profile.TutorProfileService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TutorProfileServiceImpl extends ServiceImpl<TutorProfileMapper, TutorProfile>
        implements TutorProfileService {

    @Override
    public List<TutorProfile> listVisible(CurrentUser user) {
        LambdaQueryWrapper<TutorProfile> wrapper = new LambdaQueryWrapper<>();
        return this.list(DataPermissionUtils.apply(wrapper, user,
                TutorProfile::getVisibility,
                TutorProfile::getAccountId,
                TutorProfile::getInstitutionId));
    }
}
