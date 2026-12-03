package com.lazy.examsystem.organization.config;

import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.Account;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 使用部署配置幂等初始化首个平台管理员。 */
@Component
public class Bootstrap implements ApplicationRunner {
  private final OrgMapper db;
  private final PasswordEncoder encoder;

  @Value("${exam.bootstrap.login:}")
  String login;

  @Value("${exam.bootstrap.password:}")
  String password;

  public Bootstrap(OrgMapper db, PasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (login.isBlank() && password.isBlank()) return;
    if (login.isBlank()
        || (password.length() < 12
            || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72))
      throw new IllegalArgumentException("平台初始化需要账号和至少12字符密码");
    if (db.accountByLogin(login) == null)
      db.insertAccount(
          new Account(UUID.randomUUID().toString(), login, encoder.encode(password), true, true));
  }
}
