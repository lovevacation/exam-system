package com.lazy.examsystem.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lazy.examsystem.pojo.entity.Account;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AccountMapper extends BaseMapper<Account> {
    @Update("update account set jwt_version =jwt_version+1 where id=#{accountId}")
    public int increaseJWTVersionByAccountId(Long accountId);
}
