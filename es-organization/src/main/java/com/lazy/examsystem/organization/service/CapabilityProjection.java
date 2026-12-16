package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.Role;
import java.util.*;

/** 调用者持有机构锁。只使用修改前的快照，和明确条目在同一事务提交。 */
final class CapabilityProjection {
  private CapabilityProjection() {}

  static int inherited(PermissionGraph graph, String parent) {
    return parent == null ? 0 : graph.effectiveMask(parent);
  }

  static void configure(OrgMapper db, String org, PermissionGraph before, Role target,
      Capability code, Boolean allowed) {
    if (code.contextual) return;
    boolean value = allowed != null ? allowed
        : (inherited(before, target.parentRoleId()) & code.bit) != 0;
    int mask = code.apply(before.effectiveMask(target.id()), value);
    propagate(db, org, before, target.id(), mask);
  }

  static void reparent(OrgMapper db, String org, PermissionGraph before, String target, String parent) {
    propagate(db, org, before, target, before.resolveMask(target, inherited(before, parent)));
  }

  private record Change(String id, int mask) {}

  private static void propagate(OrgMapper db, String org, PermissionGraph before, String target, int mask) {
    if (before.effectiveMask(target) == mask) return;
    Map<String, List<String>> children = new HashMap<>();
    for (Role r : before.roles.values())
      if (r.parentRoleId() != null)
        children.computeIfAbsent(r.parentRoleId(), k -> new ArrayList<>()).add(r.id());

    Map<Integer, List<String>> updates = new HashMap<>();
    var queue = new ArrayDeque<Change>();
    queue.add(new Change(target, mask));
    while (!queue.isEmpty()) {
      Change change = queue.remove();
      updates.computeIfAbsent(change.mask(), k -> new ArrayList<>()).add(change.id());
      for (String child : children.getOrDefault(change.id(), List.of())) {
        int next = before.resolveMask(child, change.mask());
        // 独立覆盖或值相同会阻断传播。未启用的定义仍然参与继承。
        if (next != before.effectiveMask(child)) queue.add(new Change(child, next));
      }
    }
    // 同一结果分批写，避免逐身份往返数据库。
    updates.forEach((value, ids) -> {
      for (int start = 0; start < ids.size(); start += 500) {
        var batch = ids.subList(start, Math.min(start + 500, ids.size()));
        require(db.updateEffectiveMask(org, value, batch) == batch.size(), 409, "身份权限更新冲突");
      }
    });
  }
}
