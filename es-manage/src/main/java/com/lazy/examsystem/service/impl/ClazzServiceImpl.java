package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.util.ActionPermissionUtils;
import com.lazy.examsystem.mapper.ClazzMapper;
import com.lazy.examsystem.pojo.entity.Clazz;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.manage.ClazzService;
import org.springframework.stereotype.Service;

@Service
public class ClazzServiceImpl extends ServiceImpl<ClazzMapper, Clazz>
        implements ClazzService {

    @Override
    public void deleteClazz(Long id, CurrentUser user) {
        Clazz existing = getById(id);
        ActionPermissionUtils.checkWritePermission(user, existing.getCreatorId(), existing.getInstitutionId());
        removeById(id);
    }
}
