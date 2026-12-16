package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.lazy.examsystem.common.permission.Capability;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class RoleCapabilityMigrationTest {
  @Test
  void upgradesExistingRolesWithoutTurningInheritedCapabilitiesIntoLocalGrants() {
    var data = new DriverManagerDataSource("jdbc:h2:mem:roleMigration;DB_CLOSE_DELAY=-1", "sa", "");
    Flyway.configure().dataSource(data).target("29").load().migrate();
    var db = new JdbcTemplate(data);
    db.update("INSERT INTO organization(id,name,root_node_id) VALUES('o','机构','n')");
    db.update("INSERT INTO org_node(id,org_id,parent_id,name) VALUES('n','o',NULL,'根')");
    db.update("""
        INSERT INTO org_role(id,org_id,node_id,parent_role_id,name,enabled) VALUES
        ('a','o','n',NULL,'上层',FALSE),('b','o','n','a','子层',TRUE),
        ('c','o','n','b','后代',TRUE),('d','o','n',NULL,'独立',TRUE)
        """);
    db.update("""
        INSERT INTO role_capability(org_id,role_id,code,allowed) VALUES
        ('o','a','PAPER_ASSEMBLE',TRUE),('o','a','GRADE',TRUE),('o','a','LEVEL_MANAGE',TRUE),
        ('o','b','GRADE',FALSE),('o','b','AI_USE',TRUE),('o','c','SELF_LEARN',TRUE),
        ('o','c','QUESTION_MAINTAIN',TRUE),('o','d','QUIZ_ASSIGN',TRUE)
        """);
    Flyway.configure().dataSource(data).load().migrate();
    assertEquals(java.util.List.of(6, 18, 27, 0),
        db.queryForList("SELECT effective_mask FROM org_role ORDER BY id", Integer.class));
    assertEquals(8, db.queryForObject("SELECT COUNT(*) FROM role_capability", Integer.class));
    assertEquals(1L, db.queryForObject("SELECT policy_revision FROM organization", Long.class));
    assertEquals(1, Capability.QUESTION_MAINTAIN.bit);
    assertEquals(2, Capability.PAPER_ASSEMBLE.bit);
    assertEquals(4, Capability.GRADE.bit);
    assertEquals(8, Capability.SELF_LEARN.bit);
    assertEquals(16, Capability.AI_USE.bit);
  }
}
