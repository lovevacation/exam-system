package com.lazy.examsystem.identity.permission;

import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.identity.cache.RedisReadCache;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.*;
import java.time.Duration;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 按机构修订读取只读权限图，人员任职和归属在本次请求中查询。 */
@Component
public class MemberPermissionRules {
  public record Topology(List<Node> nodes) {}

  public record NodeRules(List<RoleRule> roles, List<Grant> grants, List<Access> accesses) {}

  private final OrgMapper db;
  private final RedisReadCache cache;

  public MemberPermissionRules(OrgMapper db, RedisReadCache cache) {
    this.db = db;
    this.cache = cache;
  }

  public PermissionGraph read(String org, String member) {
    // 写事务可能包含尚未提交的授权变化，应走实时权限图并保留原有事务保护。
    if (!cache.enabled() || !TransactionSynchronizationManager.isCurrentTransactionReadOnly())
      return null;
    Long revision = db.policyRevision(org);
    if (revision == null) return null;
    String key = "authz:" + org + ":" + revision + ":";
    var topology =
        cache.read(
            key + "nodes",
            Topology.class,
            () -> new Topology(db.nodes(org)),
            Duration.ofMinutes(5),
            () -> revision.equals(db.policyRevision(org)));
    var appointments = db.memberAppointments(org, member);
    var assignments = appointments.stream().map(a -> new Assignment(a.roleId(), member)).toList();
    var memberships = db.memberMemberships(org, member);
    Map<String, Node> nodes = new HashMap<>();
    topology.nodes().forEach(n -> nodes.put(n.id(), n));
    // 归属和任职节点的祖先形成该成员的人员范围，只需加载这些层级的规则。
    Set<String> relevant = new LinkedHashSet<>();
    List<String> origins = new ArrayList<>();
    appointments.forEach(a -> origins.add(a.nodeId()));
    memberships.forEach(m -> origins.add(m.nodeId()));
    for (String node : origins) {
      for (Node n = nodes.get(node);
          n != null && relevant.add(n.id());
          n = nodes.get(n.parentId())) {}
    }
    List<RoleRule> roles = new ArrayList<>();
    List<Grant> grants = new ArrayList<>();
    List<Access> accesses = new ArrayList<>();
    for (String node : relevant) {
      var part =
          cache.read(
              key + "node:" + node,
              NodeRules.class,
              () -> readNode(org, node),
              Duration.ofMinutes(5),
              () -> revision.equals(db.policyRevision(org)));
      roles.addAll(part.roles());
      grants.addAll(part.grants());
      accesses.addAll(part.accesses());
    }
    // 规则和人员数据可能由多次读取组成。发现版本变化时放弃组合结果。
    if (!revision.equals(db.policyRevision(org))) return null;
    var ids = new HashSet<>(roles.stream().map(RoleRule::id).toList());
    if (assignments.stream().anyMatch(a -> !ids.contains(a.roleId()))
        || roles.stream()
            .anyMatch(r -> r.parentRoleId() != null && !ids.contains(r.parentRoleId())))
      return null;
    return new PermissionGraph(roles, topology.nodes(), assignments, grants, accesses, memberships);
  }

  private NodeRules readNode(String org, String node) {
    return new NodeRules(
        db.nodeRoles(org, node), db.nodeGrants(org, node), db.nodeAccesses(org, node));
  }
}
