package com.lazy.examsystem.common.config;

import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 开发环境测试数据初始化。
 * 只在用户不存在时才插入，已有用户跳过。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final AccountMapper accountMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        createIfNotExists("sysadmin", "123456", Role.SYSTEM_ADMIN);
        createIfNotExists("insadmin", "123456", Role.INSTITUTION_ADMIN);
        createIfNotExists("tutor1", "123456", Role.TUTOR);
        createIfNotExists("tutor2", "123456", Role.TUTOR);
        createIfNotExists("learner1", "123456", Role.LEARNER);
        createIfNotExists("learner2", "123456", Role.LEARNER);
        createIfNotExists("learner3", "123456", Role.LEARNER);

        log.info("测试账号初始化完成");
    }

    private void createIfNotExists(String username, String rawPassword, Role role) {
        if (accountMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Account>()
                        .eq(Account::getUsername, username)) > 0) {
            return; // 已存在，跳过
        }

        Account account = new Account();
        account.setUsername(username);
        account.setPassword(passwordEncoder.encode(rawPassword));
        account.setRole(role);
        account.setEnabled(true);
        account.setJwtVersion(0L);
        accountMapper.insert(account);

        log.info("创建测试账号: username={}, role={}, password=123456", username, role);
    }
}
