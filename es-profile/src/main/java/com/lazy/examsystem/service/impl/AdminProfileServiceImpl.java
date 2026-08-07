package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.AdminProfileMapper;
import com.lazy.examsystem.pojo.entity.AdminProfile;
import com.lazy.examsystem.service.profile.AdminProfileService;
import org.springframework.stereotype.Service;

@Service
public class AdminProfileServiceImpl extends ServiceImpl<AdminProfileMapper, AdminProfile>
        implements AdminProfileService {
}
