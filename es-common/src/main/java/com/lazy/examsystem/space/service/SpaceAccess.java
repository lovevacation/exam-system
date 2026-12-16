package com.lazy.examsystem.space.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import org.springframework.stereotype.Service;

/** Shared gate. Resource bodies still require their type-specific business projection. */
@Service
public class SpaceAccess {
  private final OrganizationAccess organization;
  private final SpaceMapper spaces;

  public SpaceAccess(OrganizationAccess organization, SpaceMapper spaces) {
    this.organization = organization;
    this.spaces = spaces;
  }

  /** 一次读取成员权限图，供同一列表的多个空间重复计算档位。 */
  public java.util.function.ToIntFunction<String> configuredLevels(String org, String actor) {
    var member = organization.activeMember(org, actor);
    if (member.isEmpty()) return ignored -> 0;
    var g = organization.graph(org, member.get().id());
    g.indexSpaces();
    return space -> g.memberLevel(member.get().id(), space);
  }

  public int configuredLevel(String org, String actor, String space) {
    var member = organization.activeMember(org, actor);
    if (member.isEmpty()) return 0;
    String id = member.get().id();
    return organization.graph(org, id).memberLevel(id, space);
  }

  public int effectiveLevel(Space s, String actor) {
    return effectiveLevel(s, configuredLevel(s.orgId(), actor, s.id()));
  }

  // 启用且对外开放的空间至少授予读取。调用入口先校验登录和适用的成员资格。
  public int effectiveLevel(Space s, int configured) {
    return s.status() == Status.ACTIVE ? Math.max(s.publicRead() ? 1 : 0, configured) : 0;
  }

  public Space requireLevel(String org, String actor, String space, int level, boolean recovery) {
    require(level >= 1 && level <= 3, 400, "非法空间动作");
    Space s = spaces.space(org, space);
    require(s != null && s.status() != Status.DELETED, 404, "空间不存在或不可访问");
    int configured = configuredLevel(org, actor, space);
    int effective = effectiveLevel(s, configured);
    // 停用空间只允许管理档位走恢复入口，实际资源访问仍使用普通读取规则。
    boolean allowed = effective >= level || (recovery && level == 3 && configured == 3);
    require(allowed, 404, "空间不存在或不可访问");
    return s;
  }

  public Ref requireReference(String org, String actor, String space, String ref, int level) {
    requireLevel(org, actor, space, level, false);
    Ref f = spaces.ref(org, ref);
    require(f != null && f.spaceId().equals(space), 404, "引用不存在或不可访问");
    // 空间引用只对已交接到空间阶段且仍可用的资源生效。
    Resource r = spaces.resource(org, f.resourceId());
    require(r != null && r.available() && r.stage().equals("SPACE"), 404, "资源不可访问");
    return f;
  }
}
