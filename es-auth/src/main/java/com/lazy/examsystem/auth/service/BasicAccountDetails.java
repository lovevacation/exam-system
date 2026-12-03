package com.lazy.examsystem.auth.service;

import com.lazy.examsystem.persistence.OrgMapper;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 将账号状态和密码摘要转换为 Spring Security 的 HTTP Basic 认证资料。 */
@Service("users")
public class BasicAccountDetails implements UserDetailsService {
  private final OrgMapper accounts;

  public BasicAccountDetails(OrgMapper accounts) {
    this.accounts = accounts;
  }

  @Override
  public UserDetails loadUserByUsername(String login) {
    var account = accounts.accountByLogin(login);
    if (account == null) throw new UsernameNotFoundException("账号不存在");
    return User.withUsername(account.id())
        .password(account.passwordHash())
        .disabled(!account.active())
        .roles(account.platformAdmin() ? "PLATFORM_ADMIN" : "USER")
        .build();
  }
}
