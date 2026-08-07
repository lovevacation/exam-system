package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.DataPermissionUtils;
import com.lazy.examsystem.mapper.LearnerProfileMapper;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.profile.LearnerProfileService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class LearnerProfileServiceImpl extends ServiceImpl<LearnerProfileMapper, LearnerProfile>
        implements LearnerProfileService {

    @Override
    public List<LearnerProfile> listVisible(CurrentUser user) {
        LambdaQueryWrapper<LearnerProfile> wrapper = new LambdaQueryWrapper<>();
        return this.list(DataPermissionUtils.apply(wrapper, user,
                LearnerProfile::getVisibility,
                LearnerProfile::getAccountId,
                LearnerProfile::getInstitutionId));
    }
}
