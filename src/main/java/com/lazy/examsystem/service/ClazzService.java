package com.lazy.examsystem.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.lazy.examsystem.pojo.entity.Clazz;
import com.lazy.examsystem.pojo.runTime.CurrentUser;

public interface ClazzService extends IService<Clazz> {
    void deleteClazz(Long id, CurrentUser user);
}
