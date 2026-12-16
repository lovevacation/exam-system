package db.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** 固化迁移当时的位定义。按机构逐层回填，包括未启用但仍用于继承的定义。 */
public class V31__backfill_role_capabilities extends BaseJavaMigration {
  private static final Map<String, Integer> BITS =
      Map.of("QUESTION_MAINTAIN", 1, "PAPER_ASSEMBLE", 2, "GRADE", 4, "SELF_LEARN", 8, "AI_USE", 16);

  @Override
  public void migrate(Context context) throws SQLException {
    Connection db = context.getConnection();
    List<String> orgs = new ArrayList<>();
    try (var q = db.createStatement(); var rows = q.executeQuery("SELECT id FROM organization")) {
      while (rows.next()) orgs.add(rows.getString(1));
    }
    for (String org : orgs) backfill(db, org);
    // 旧版本节点缓存没有 effectiveMask。
    try (var q = db.createStatement()) {
      q.executeUpdate("UPDATE organization SET policy_revision=policy_revision+1");
    }
  }

  private void backfill(Connection db, String org) throws SQLException {
    Map<String, List<String>> children = new HashMap<>();
    Map<String, Integer> explicit = new HashMap<>(), allowed = new HashMap<>();
    int count = 0;
    try (var q = db.prepareStatement(
        "SELECT id,parent_role_id FROM org_role WHERE org_id=? AND deleted=FALSE")) {
      q.setString(1, org);
      try (var rows = q.executeQuery()) {
        while (rows.next()) {
          children.computeIfAbsent(rows.getString(2), k -> new ArrayList<>()).add(rows.getString(1));
          count++;
        }
      }
    }
    try (var q = db.prepareStatement(
        "SELECT role_id,code,allowed FROM role_capability WHERE org_id=?")) {
      q.setString(1, org);
      try (var rows = q.executeQuery()) {
        while (rows.next()) {
          Integer bit = BITS.get(rows.getString(2));
          if (bit == null) continue;
          String id = rows.getString(1);
          explicit.merge(id, bit, (a, b) -> a | b);
          if (rows.getBoolean(3)) allowed.merge(id, bit, (a, b) -> a | b);
        }
      }
    }
    record Next(String id, int inherited) {}
    var queue = new ArrayDeque<Next>();
    for (String id : children.getOrDefault(null, List.of())) queue.add(new Next(id, 0));
    int done = 0;
    try (var q = db.prepareStatement("UPDATE org_role SET effective_mask=? WHERE org_id=? AND id=?")) {
      while (!queue.isEmpty()) {
        Next r = queue.remove();
        int mask = (r.inherited() & ~explicit.getOrDefault(r.id(), 0)) | allowed.getOrDefault(r.id(), 0);
        for (String child : children.getOrDefault(r.id(), List.of())) queue.add(new Next(child, mask));
        q.setInt(1, mask);
        q.setString(2, org);
        q.setString(3, r.id());
        q.addBatch();
        if (++done % 500 == 0) q.executeBatch();
      }
      if (done % 500 != 0) q.executeBatch();
    }
    if (done != count) throw new SQLException("身份继承存在环或父身份不可用，机构 " + org);
  }
}
