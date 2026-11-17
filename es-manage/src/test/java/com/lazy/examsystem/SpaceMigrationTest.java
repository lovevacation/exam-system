package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class SpaceMigrationTest {
  @Test
  void upgradesExistingV1SpaceWithoutDiscardingGrants() {
    var data = new DriverManagerDataSource("jdbc:h2:mem:migration;DB_CLOSE_DELAY=-1", "sa", "");
    Flyway.configure().dataSource(data).target("1").load().migrate();
    var jdbc = new JdbcTemplate(data);
    jdbc.update("INSERT INTO organization(id,name,root_node_id) VALUES('o','机构','n')");
    jdbc.update("INSERT INTO org_node(id,org_id,parent_id,name) VALUES('n','o',NULL,'根')");
    jdbc.update(
        "INSERT INTO org_role(id,org_id,node_id,parent_role_id,name,enabled)"
            + " VALUES('r','o','n',NULL,'管理',TRUE)");
    jdbc.update("INSERT INTO space(id,org_id,name) VALUES('s','o','旧空间')");
    jdbc.update(
        "INSERT INTO role_space_access(org_id,role_id,space_id,access_level)"
            + " VALUES('o','r','s',3)");
    Flyway.configure().dataSource(data).load().migrate();
    assertEquals(
        "ACTIVE", jdbc.queryForObject("SELECT status FROM space WHERE id='s'", String.class));
    assertEquals(
        false, jdbc.queryForObject("SELECT public_read FROM space WHERE id='s'", Boolean.class));
    assertEquals(
        3,
        jdbc.queryForObject(
            "SELECT access_level FROM role_space_access WHERE space_id='s'", Integer.class));
  }
}
