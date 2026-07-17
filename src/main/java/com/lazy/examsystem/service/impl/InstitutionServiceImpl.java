package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.InstitutionMapper;
import com.lazy.examsystem.pojo.entity.Institution;
import com.lazy.examsystem.service.InstitutionService;
import org.springframework.stereotype.Service;

@Service
public class InstitutionServiceImpl extends ServiceImpl<InstitutionMapper, Institution>
        implements InstitutionService {
}
