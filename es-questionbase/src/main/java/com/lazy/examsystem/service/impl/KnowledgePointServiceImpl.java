package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.KnowledgePointMapper;
import com.lazy.examsystem.pojo.entity.KnowledgePoint;
import com.lazy.examsystem.service.questionbase.KnowledgePointService;
import org.springframework.stereotype.Service;

@Service
public class KnowledgePointServiceImpl extends ServiceImpl<KnowledgePointMapper, KnowledgePoint>
        implements KnowledgePointService {
}
