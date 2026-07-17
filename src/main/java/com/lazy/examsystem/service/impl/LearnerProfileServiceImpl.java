package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.LearnerProfileMapper;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.service.LearnerProfileService;
import org.springframework.stereotype.Service;

@Service
public class LearnerProfileServiceImpl extends ServiceImpl<LearnerProfileMapper, LearnerProfile>
        implements LearnerProfileService {
}
