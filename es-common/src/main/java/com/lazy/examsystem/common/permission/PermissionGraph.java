package com.lazy.examsystem.common.permission;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.persistence.Rows.*;
import java.util.*;

/** A snapshot loaded under the organization lock for every authority-sensitive write. */
public final class PermissionGraph {
  public final Map<String, Role> roles = new HashMap<>();
  public final Map<String, Node> nodes = new HashMap<>();
  public final List<Assignment> assignments;
  private final Map<String, Set<String>> appointments = new HashMap<>();
  private final Map<String, Set<String>> populationOrigins = new HashMap<>();
  private final Map<String, List<Role>> branchCache = new HashMap<>();
  private final Map<String, Integer> masks = new HashMap<>();
  private final Map<String, List<Role>> heldCache = new HashMap<>();
  private final List<Grant> grants;
  private Map<String, EnumMap<Capability, Boolean>> localGrants;
  private Map<String, Map<String, Integer>> accessIndex;
  private Set<String> spaceIds;
  private final List<Access> accesses;

  public PermissionGraph(
      List<RoleRule> rs,
      List<Node> ns,
      List<Assignment> as,
      List<Grant> gs,
      List<Access> xs,
      List<NodeMembership> ms) {
    for (RoleRule r : rs) {
      roles.put(r.id(), r.role());
      masks.put(r.id(), r.effectiveMask());
    }
    ns.forEach(n -> nodes.put(n.id(), n));
    assignments = List.copyOf(as);
    for (Assignment a : as) {
      appointments.computeIfAbsent(a.memberId(), k -> new HashSet<>()).add(a.roleId());
      populationOrigins.computeIfAbsent(a.memberId(), k -> new HashSet<>())
          .add(role(a.roleId()).nodeId());
    }
    for (NodeMembership m : ms)
      populationOrigins.computeIfAbsent(m.memberId(), k -> new HashSet<>()).add(m.nodeId());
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

  /** 仅查通用功能时无需解析明确配置。上下文判定和修改继承关系时再构建。 */
  private EnumMap<Capability, Boolean> explicit(String role) {
    if (localGrants == null) {
      localGrants = new HashMap<>();
      for (Grant g : grants)
        localGrants.computeIfAbsent(g.roleId(), k -> new EnumMap<>(Capability.class))
            .put(Capability.valueOf(g.code()), g.allowed());
    }
    return localGrants.get(role);
  }

  public boolean local(String role, Capability code) {
    var entries = explicit(role);
    return entries != null && Boolean.TRUE.equals(entries.get(code));
  }

  public int effectiveMask(String id) {
    Integer mask = masks.get(id);
    require(mask != null, 404, "身份不存在");
    return mask;
  }

  public boolean capability(String role, Capability code) {
    return code.contextual ? local(role, code) : (effectiveMask(role) & code.bit) != 0;
  }

  /** 写入时用本层明确条目覆盖父身份，false 和缺行不能合并。 */
  public int resolveMask(String id, int inherited) {
    var entries = explicit(id);
    if (entries != null) {
      for (var grant : entries.entrySet())
        inherited = grant.getKey().apply(inherited, grant.getValue());
    }
    return inherited;
  }

  /** 列表与批量校验共用稀疏索引，单次查询不承担建表成本。 */
  public void indexSpaces() {
    if (accessIndex != null) return;
    accessIndex = new HashMap<>();
    for (Access a : accesses)
      accessIndex.computeIfAbsent(a.roleId(), k -> new HashMap<>()).put(a.spaceId(), a.accessLevel());
  }

  public Set<String> spaceIds() {
    if (spaceIds == null) {
      indexSpaces();
      spaceIds = accesses.stream().map(Access::spaceId)
          .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    return spaceIds;
  }

  /** 沿当前身份向上查找最接近的空间授权。显式档位 0 会停止继承。 */
  public int level(String role, String space) {
    for (Role r : chain(role)) {
      if (accessIndex != null) {
        Integer level = accessIndex.getOrDefault(r.id(), Map.of()).get(space);
        if (level != null) return level;
      } else {
        for (Access a : accesses)
          if (a.roleId().equals(r.id()) && a.spaceId().equals(space)) return a.accessLevel();
      }
    }
    return 0;
  }

  public boolean explicitlyAssigned(String member, String role) {
    return appointments.getOrDefault(member, Set.of()).contains(role);
  }

  public boolean inPopulation(String member, String node) {
    return populationOrigins.getOrDefault(member, Set.of()).stream().anyMatch(n -> inside(n, node));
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
    return branchCache.computeIfAbsent(
        member,
        m -> {
          var all = held(m);
          if (all.size() < 2) return all;
          Set<String> ancestors = new HashSet<>();
          for (Role r : all)
            for (Role p : chain(r.id()))
              if (!p.id().equals(r.id())) ancestors.add(p.id());
          return all.stream().filter(r -> !ancestors.contains(r.id())).toList();
        });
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
