package com.lazy.examsystem.auth.service;

import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.Organization;
import java.time.Instant;
import org.springframework.stereotype.Service;

/** 读取会话对应的有效账号，并复核当前机构成员绑定。 */
@Service
public class SessionAccounts {
  private final OrgMapper organizations;

  public SessionAccounts(OrgMapper organizations) {
    this.organizations = organizations;
  }

  public record BrowserSession(
      String accountId, String login, boolean platformAdmin, Instant expiresAt,
      Organization organization) {}

  public BrowserSession browserSession(AccountSessions.Session session) {
    var account = organizations.account(session.accountId());
    if (account == null || !account.active()) throw AccountSessions.unauthorized();
    var organization = session.orgId() == null || session.memberId() == null
        ? null : organizations.organizationForSession(session.orgId(), session.memberId(), session.accountId());
    return new BrowserSession(account.id(), account.loginKey(), account.platformAdmin(),
        session.expiresAt(), organization);
  }

  public void requireBinding(String requestedOrg, String org, String member, String account) {
    if (!requestedOrg.equals(org) || member == null)
      throw new DomainException(403, "请先选择对应机构");
    // 同一账号可以解绑后绑定其他成员，旧会话仍必须匹配当前成员编号。
    var current = organizations.activeMember(org, account);
    if (current == null || !member.equals(current.id()))
      throw new DomainException(403, "机构成员绑定已变化");
  }
}
