package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.dto.AccountDto;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.runTime.AccountStatusRedis;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {
    private final RedisTemplate<String, Object> redisTemplate;

    @Override
    public UserDetails loadUserByUsername(String username) {
        Account account = this.lambdaQuery().eq(Account::getUsername, username).one();
        if (account == null) {
            account = this.supportPhoneNumberAndEmail(username);
            if (account == null) {
                throw new UsernameNotFoundException("用户不存在");
            }
        }
        return User.withUsername(account.getUsername())
                .password(account.getPassword())
                .roles(account.getRole().name())
                .build();
    }

    private Account supportPhoneNumberAndEmail(String phoneNumberOrEmail) {
        return this.lambdaQuery().eq(Account::getPhone, phoneNumberOrEmail).one() == null ? this.lambdaQuery().eq(Account::getEmail, phoneNumberOrEmail).one() : null;
    }

    @Override
    public void updateAccount(Long id, AccountDto dto) {
        Account account = new Account();
        account.setId(id);
        BeanUtils.copyProperties(dto, account);
        if (!updateById(account)) {
            throw new IllegalArgsException("更新失败，账号不存在");
        }
    }

    @Override
    public CurrentUser buildCurrentUser(Long accountId) {
        AccountStatusRedis cache = (AccountStatusRedis) redisTemplate.opsForHash()
                .get(accountId.toString(), "accountStatus");

        if (cache != null) {
            return CurrentUser.builder()
                    .accountId(accountId)
                    .role(cache.getRole())
                    .institutionId(cache.getInstitutionId())
                    .build();
        }
        cache = new AccountStatusRedis();
        // Redis 未命中 → 回源 DB
        Account account = getById(accountId);
        BeanUtils.copyProperties(account, cache);
        redisTemplate.opsForHash().put(accountId.toString(), "accountStatus", cache);
        return CurrentUser.builder()
                .accountId(accountId)
                .role(account.getRole())
                .institutionId(account.getInstitutionId())
                .build();
    }
}
