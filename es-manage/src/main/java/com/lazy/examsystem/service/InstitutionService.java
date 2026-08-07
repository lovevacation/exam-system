package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Institution;

public interface InstitutionService extends IService<Institution> {
    void createWithAdmin(Institution institution, Long accountId, String teacherNo);
}
