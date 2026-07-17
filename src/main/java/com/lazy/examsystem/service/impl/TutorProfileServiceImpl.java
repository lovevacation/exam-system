package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.TutorProfileMapper;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.service.TutorProfileService;
import org.springframework.stereotype.Service;


@Service
public class TutorProfileServiceImpl extends ServiceImpl<TutorProfileMapper, TutorProfile>
        implements TutorProfileService {
}
