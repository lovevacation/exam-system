package com.lazy.examsystem.space;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.PermissionGraph;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import org.springframework.stereotype.Service;

/** Shared gate. Resource bodies still require their type-specific business projection. */
@Service
public class SpaceAccess {
  private final OrgMapper orgs;
  private final SpaceMapper spaces;

  public SpaceAccess(OrgMapper orgs, SpaceMapper spaces) {
    this.orgs = orgs;
    this.spaces = spaces;
  }

  public java.util.function.ToIntFunction<String> configuredLevels(String org, String actor) {
    if (actor == null) return ignored -> 0;
    var account = orgs.account(actor);
    if (account == null || !account.active()) return ignored -> 0;
    var member =
        orgs.members(org).stream()
            .filter(m -> m.active() && m.accountId().equals(actor))
            .findFirst();
    if (member.isEmpty()) return ignored -> 0;
    var g =
        new PermissionGraph(
            orgs.roles(org),
            orgs.nodes(org),
            orgs.assignments(org),
            orgs.grants(org),
            orgs.accesses(org),
            orgs.memberships(org));
    return space -> g.memberLevel(member.get().id(), space);
  }

  public int configuredLevel(String org, String actor, String space) {
    return configuredLevels(org, actor).applyAsInt(space);
  }

  public int effectiveLevel(Space s, String actor) {
    return s.status() != Status.ACTIVE
        ? 0
        : Math.max(s.publicRead() ? 1 : 0, configuredLevel(s.orgId(), actor, s.id()));
  }

  public Space requireLevel(String org, String actor, String space, int level, boolean recovery) {
    require(level >= 1 && level <= 3, 400, "非法空间动作");
    Space s = spaces.space(org, space);
    require(s != null && s.status() != Status.DELETED, 404, "空间不存在或不可访问");
    int configured = configuredLevel(org, actor, space);
    int effective = s.status() == Status.ACTIVE ? Math.max(s.publicRead() ? 1 : 0, configured) : 0;
    boolean allowed = effective >= level || (recovery && level == 3 && configured == 3);
    require(allowed, 404, "空间不存在或不可访问");
    return s;
  }

  public Ref requireReference(String org, String actor, String space, String ref, int level) {
    requireLevel(org, actor, space, level, false);
    Ref f = spaces.ref(org, ref);
    require(f != null && f.spaceId().equals(space), 404, "引用不存在或不可访问");
    Resource r = spaces.resource(org, f.resourceId());
    require(r != null && r.available() && r.stage().equals("SPACE"), 404, "资源不可访问");
    return f;
  }
}
