package com.lazy.examsystem.persistence;

public final class Rows {
  private Rows() {}

  public record Account(
      String id, String loginKey, String passwordHash, boolean platformAdmin, boolean active) {}

  public record Organization(String id, String name, String rootNodeId, long policyRevision) {}

  public record Member(String id, String orgId, String accountId, String name, boolean active) {}

  public record Node(String id, String orgId, String parentId, String name) {}

  public record Role(
      String id, String orgId, String nodeId, String parentRoleId, String name, boolean enabled) {}

  public record NodeMembership(String nodeId, String memberId) {}

  public record Assignment(String roleId, String memberId) {}

  public record Grant(String roleId, String code, boolean allowed) {}

  public record Audit(
      String id,
      String actorAccountId,
      String action,
      String targetId,
      String detail,
      java.time.LocalDateTime occurredAt) {}

  public record Access(String roleId, String spaceId, int accessLevel) {}
}
