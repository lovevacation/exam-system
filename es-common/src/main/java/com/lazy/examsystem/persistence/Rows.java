package com.lazy.examsystem.persistence;

/** 共享机构查询使用的行投影。 */
public final class Rows {
  private Rows() {}

  public record Account(
      String id, String loginKey, String passwordHash, boolean platformAdmin, boolean active) {}

  public record Organization(String id, String name, String rootNodeId, long policyRevision) {}

  public record Member(String id, String orgId, String accountId, String name, boolean active) {}

  public record Node(String id, String orgId, String parentId, String name) {}

  public record Role(
      String id, String orgId, String nodeId, String parentRoleId, String name, boolean enabled) {}

  /** 仅供鉴权和内部节点缓存使用，目录接口仍返回 Role。 */
  public record RoleRule(
      String id, String orgId, String nodeId, String parentRoleId, String name, boolean enabled,
      int effectiveMask) {
    public Role role() {
      return new Role(id, orgId, nodeId, parentRoleId, name, enabled);
    }
  }

  public record NodeMembership(String nodeId, String memberId) {}

  public record Assignment(String roleId, String memberId) {}

  public record Grant(String roleId, String code, boolean allowed) {}

  public record Audit(
      String id,
      String actorAccountId,
      String action,
      String targetId,
      String detail,
      java.time.LocalDateTime occurredAt,
      String requestId) {}

  public record Access(String roleId, String spaceId, int accessLevel) {}
}
