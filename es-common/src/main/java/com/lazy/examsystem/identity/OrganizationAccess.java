package com.lazy.examsystem.identity;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.common.PermissionGraph;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.Member;
import org.springframework.stereotype.Service;

@Service
public class OrganizationAccess {
  private final OrgMapper orgs;

  public OrganizationAccess(OrgMapper orgs) {
    this.orgs = orgs;
  }

  public Member member(String org, String actor) {
    var account = actor == null ? null : orgs.account(actor);
    require(account != null && account.active(), 403, "账号无效");
    return orgs.members(org).stream()
        .filter(m -> m.active() && m.accountId().equals(actor))
        .findFirst()
        .orElseThrow(() -> new DomainException(403, "不是本机构有效人员"));
  }

  public PermissionGraph graph(String org) {
    return new PermissionGraph(
        orgs.roles(org),
        orgs.nodes(org),
        orgs.assignments(org),
        orgs.grants(org),
        orgs.accesses(org),
        orgs.memberships(org));
  }
}
