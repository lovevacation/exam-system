package com.lazy.examsystem.common.config;

import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final AccountMapper accountMapper;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        seedRolesAndPermissions();
        createIfNotExists("tutor1", "123456", Role.TUTOR);
        createIfNotExists("tutor2", "123456", Role.TUTOR);
        createIfNotExists("learner1", "123456", Role.LEARNER);
        createIfNotExists("learner2", "123456", Role.LEARNER);
        createIfNotExists("learner3", "123456", Role.LEARNER);
        log.info("测试账号初始化完成");
    }

    private void seedRolesAndPermissions() {
        String[] roles = {"INSTITUTION_ADMIN","TUTOR","LEARNER"};
        for (String r : roles) {
            jdbcTemplate.update("INSERT IGNORE INTO role (name, label) VALUES (?, ?)", r, r);
        }
        String[][] perms = {
            {"identity:tutor","教师身份"},{"identity:learner","学生身份"},
            {"data:view_all","查看全平台数据"},{"data:write_all","修改全平台数据"},
            {"data:view_institution","查看本机构数据"},{"data:write_institution","修改本机构数据"},
            {"admin:ban","封禁用户"},{"admin:role_change","修改角色"},{"admin:manage_users","管理用户资料"},
            {"question:create","创建题目"},{"question:edit_own","修改自己的题目"},{"question:delete_own","删除自己的题目"},
            {"exam:create","创建考试"},{"exam:edit_own","修改自己的考试"},
            {"exam_paper:create","创建试卷"},{"exam_paper:edit_own","修改自己的试卷"},
            {"submission:create","提交答卷"},{"submission:view_own","查看自己答卷"},
            {"course:create","创建课程"},{"course:edit","修改课程"},
            {"institution:create","创建机构"},
            {"question:*","题库全权"},{"exam:*","考试全权"},{"course:*","课程全权"},{"institution:*","机构全权"},
        };
        for (String[] p : perms) {
            jdbcTemplate.update("INSERT IGNORE INTO permission (code) VALUES (?)", p[0]);
        }
        // TUTOR 角色绑定身份 + 基础权限
        bindRole("TUTOR", "identity:tutor", "question:create", "question:edit_own",
                "question:delete_own", "exam:create", "exam:edit_own",
                "exam_paper:create", "exam_paper:edit_own");
        // LEARNER 角色绑定身份 + 基础权限
        bindRole("LEARNER", "identity:learner", "submission:create", "submission:view_own");
        log.info("角色与权限初始化完成");
    }

    private void bindRole(String roleName, String... permissionCodes) {
        Long roleId = jdbcTemplate.queryForObject(
                "SELECT id FROM role WHERE name = ?", Long.class, roleName);
        if (roleId == null) return;
        for (String code : permissionCodes) {
            Long permId = jdbcTemplate.queryForObject(
                    "SELECT id FROM permission WHERE code = ?", Long.class, code);
            if (permId == null) continue;
            jdbcTemplate.update("INSERT IGNORE INTO role_permission_rel (role_id, permission_id) VALUES (?, ?)",
                    roleId, permId);
        }
    }

    private void createIfNotExists(String username, String rawPassword, Role role) {
        if (accountMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Account>()
                        .eq(Account::getUsername, username)) > 0) {
            return;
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
