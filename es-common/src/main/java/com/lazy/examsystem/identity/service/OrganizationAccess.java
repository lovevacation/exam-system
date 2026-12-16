package com.lazy.examsystem.identity.service;
import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.identity.GatewayAuthenticatedAccount;
import com.lazy.examsystem.identity.permission.MemberPermissionRules;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.Member;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** 集中核验账号、机构成员及平台管理员资格。 */
@Service
public class OrganizationAccess {
  private final OrgMapper orgs;

  private final MemberPermissionRules rules;
  private final Optional<GatewayAuthenticatedAccount> gatewayAccount;

  public OrganizationAccess(
      OrgMapper orgs,
      MemberPermissionRules rules,
      Optional<GatewayAuthenticatedAccount> gatewayAccount) {
    this.rules = rules;
    this.orgs = orgs;
    this.gatewayAccount = gatewayAccount;
  }

  public Member member(String org, String actor) {
    return activeMember(org, actor).orElseThrow(() -> new DomainException(403, "需要有效账号和机构成员身份"));
  }

  public Optional<Member> activeMember(String org, String actor) {
    if (!authenticatedAccount(actor)) return Optional.empty();
    return Optional.ofNullable(orgs.activeMember(org, actor));
  }

  public boolean gatewayAuthenticated(String actor) {
    return gatewayAccount.filter(account -> account.matches(actor)).isPresent();
  }

  /** 拆分服务可复用已验签的账号状态，机构成员资格仍单独读取。 */
  public boolean authenticatedAccount(String actor) {
    return gatewayAuthenticated(actor) || activeAccount(actor);
  }

  public boolean activeAccount(String actor) {
    var account = actor == null ? null : orgs.account(actor);
    return account != null && account.active();
  }

  public Member requireCapability(String org, String actor, String node, Capability capability) {
    Member member = member(org, actor);
    require(
        graph(org, member.id()).allowsOperation(member.id(), node, capability),
        403,
        "缺少操作权限 " + capability);
    return member;
  }

  public PermissionGraph graph(String org, String member) {
    var scoped = rules.read(org, member);
    return scoped == null ? graph(org) : scoped;
  }

  /** 给批量选人和权限写入提供包含全部人员关系的权限图。 */
  public PermissionGraph graph(String org) {
    return new PermissionGraph(
        orgs.roleRules(org),
        orgs.nodes(org),
        orgs.assignments(org),
        orgs.grants(org),
        orgs.accesses(org),
        orgs.memberships(org));
  }
}
