package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.PermissionMapper;
import com.lazy.examsystem.pojo.entity.Permission;
import com.lazy.examsystem.service.auth.PermissionService;
import org.springframework.stereotype.Service;

@Service
public class PermissionServiceImpl extends ServiceImpl<PermissionMapper, Permission>
        implements PermissionService {
}
