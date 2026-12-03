package com.lazy.examsystem.common.permission;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.persistence.Rows.*;
import java.util.*;

/** A snapshot loaded under the organization lock for every authority-sensitive write. */
public final class PermissionGraph {
  public final Map<String, Role> roles = new HashMap<>();
  public final Map<String, Node> nodes = new HashMap<>();
  public final List<Assignment> assignments;
  private final List<NodeMembership> memberships;
  private final Map<String, List<Role>> heldCache = new HashMap<>();
  private final List<Grant> grants;
  private final List<Access> accesses;

  public PermissionGraph(
      List<Role> rs,
      List<Node> ns,
      List<Assignment> as,
      List<Grant> gs,
      List<Access> xs,
      List<NodeMembership> ms) {
    rs.forEach(r -> roles.put(r.id(), r));
    ns.forEach(n -> nodes.put(n.id(), n));
    assignments = List.copyOf(as);
    memberships = List.copyOf(ms);
    grants = List.copyOf(gs);
    accesses = List.copyOf(xs);
  }

  public Role role(String id) {
    Role r = roles.get(id);
    require(r != null, 404, "身份不存在");
    return r;
  }

  public boolean inside(String node, String root) {
    Set<String> seen = new HashSet<>();
    while (node != null && seen.add(node)) {
      if (node.equals(root)) return true;
      Node n = nodes.get(node);
      node = n == null ? null : n.parentId();
    }
    return false;
  }

  public List<Role> chain(String id) {
    List<Role> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    while (id != null) {
      require(seen.add(id), 409, "身份继承形成环");
      Role r = role(id);
      out.add(r);
      id = r.parentRoleId();
    }
    return out;
  }

  public boolean local(String role, Capability code) {
    return grants.stream()
        .anyMatch(g -> g.roleId().equals(role) && g.code().equals(code.name()) && g.allowed());
  }

  public boolean capability(String role, Capability code) {
    if (code.contextual) return local(role, code);
    for (Role r : chain(role)) {
      Optional<Grant> g =
          grants.stream()
              .filter(x -> x.roleId().equals(r.id()) && x.code().equals(code.name()))
              .findFirst();
      if (g.isPresent()) return g.get().allowed();
    }
    return false;
  }

  /** 沿当前身份向上查找最接近的空间授权。显式档位 0 会停止继承。 */
  public int level(String role, String space) {
    for (Role r : chain(role)) {
      Optional<Access> a =
          accesses.stream()
              .filter(x -> x.roleId().equals(r.id()) && x.spaceId().equals(space))
              .findFirst();
      if (a.isPresent()) return a.get().accessLevel();
    }
    return 0;
  }

  public boolean explicitlyAssigned(String member, String role) {
    return assignments.stream()
        .anyMatch(a -> a.memberId().equals(member) && a.roleId().equals(role));
  }

  public boolean inPopulation(String member, String node) {
    return memberships.stream()
            .anyMatch(m -> m.memberId().equals(member) && inside(m.nodeId(), node))
        || assignments.stream()
            .anyMatch(a -> a.memberId().equals(member) && inside(role(a.roleId()).nodeId(), node));
  }

  /** 直接任职或同时满足本层人员范围与父身份归属时，成员才被划入该身份。 */
  private boolean classified(
      String member, Role r, Map<String, Boolean> memo, Set<String> visiting) {
    if (memo.containsKey(r.id())) return memo.get(r.id());
    require(visiting.add(r.id()), 409, "身份继承形成环");
    boolean value =
        explicitlyAssigned(member, r.id())
            || (r.parentRoleId() != null
                && inPopulation(member, r.nodeId())
                && classified(member, role(r.parentRoleId()), memo, visiting));
    visiting.remove(r.id());
    memo.put(r.id(), value);
    return value;
  }

  public boolean inheritedMember(String member, String roleId) {
    Role r = role(roleId);
    return r.parentRoleId() != null
        && inPopulation(member, r.nodeId())
        && classified(member, role(r.parentRoleId()), new HashMap<>(), new HashSet<>());
  }

  public List<Role> held(String member) {
    return heldCache.computeIfAbsent(
        member,
        m -> {
          Map<String, Boolean> memo = new HashMap<>();
          return roles.values().stream()
              .filter(Role::enabled)
              .filter(r -> classified(member, r, memo, new HashSet<>()))
              .sorted(Comparator.comparing(Role::id))
              .toList();
        });
  }

  /** 继承链保留最具体的有效身份，独立链分别结算后再合并。 */
  public List<Role> branches(String member) {
    List<Role> held = held(member);
    return held.stream()
        .filter(
            r ->
                held.stream()
                    .noneMatch(
                        c ->
                            !c.id().equals(r.id())
                                && chain(c.id()).stream().anyMatch(p -> p.id().equals(r.id()))))
        .toList();
  }

  public boolean allowed(String member, String context, Capability c) {
    return c.contextual
        ? held(member).stream().anyMatch(r -> r.nodeId().equals(context) && local(r.id(), c))
        : branches(member).stream().anyMatch(r -> capability(r.id(), c));
  }

  public int memberLevel(String member, String space) {
    return branches(member).stream().mapToInt(r -> level(r.id(), space)).max().orElse(0);
  }

  /**
   * Business-use decision. Grant configuration still compares the identity's capability directly.
   */
  public boolean allowsOperation(String member, String node, Capability capability) {
    if (capability == Capability.GRADE) {
      return nodes.containsKey(node)
          && inPopulation(member, node)
          && branches(member).stream()
              .filter(role -> inside(role.nodeId(), node))
              .anyMatch(role -> capability(role.id(), Capability.GRADE));
    }
    return allowed(member, node, capability);
  }

  /** 管理资格从所选节点查找，目标可位于该节点或其下级。 */
  public List<Role> managersAt(String member, String contextNodeId, String targetNode) {
    require(nodes.containsKey(contextNodeId), 404, "操作层级不存在");
    require(inside(targetNode, contextNodeId), 403, "目标超出操作层级");
    var candidates =
        held(member).stream()
            .filter(
                role ->
                    role.nodeId().equals(contextNodeId)
                        && local(role.id(), Capability.LEVEL_MANAGE))
            .toList();
    require(!candidates.isEmpty(), 403, "操作层级内没有管理资格");
    return candidates;
  }

  public Role manager(String member, String actorRole, String targetNode) {
    Role r = role(actorRole);
    require(
        held(member).contains(r)
            && local(r.id(), Capability.LEVEL_MANAGE)
            && inside(targetNode, r.nodeId()),
        403,
        "没有该范围的管理资格");
    return r;
  }
}
