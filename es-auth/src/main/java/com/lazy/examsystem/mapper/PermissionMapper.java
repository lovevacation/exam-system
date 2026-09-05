package com.lazy.examsystem.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lazy.examsystem.pojo.entity.Permission;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PermissionMapper extends BaseMapper<Permission> {
}
