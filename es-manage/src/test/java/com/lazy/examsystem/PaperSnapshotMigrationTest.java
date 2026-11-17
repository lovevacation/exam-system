package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class PaperSnapshotMigrationTest {
  @Test
  void oldCompletedFrameworkIsReopenedInsteadOfFabricatingUnauthorizedSnapshot() {
    var data = new DriverManagerDataSource("jdbc:h2:mem:oldpaper;DB_CLOSE_DELAY=-1", "sa", "");
    Flyway.configure().dataSource(data).target("5").load().migrate();
    var sql = new JdbcTemplate(data);
    sql.update(
        "INSERT INTO account(id,login_key,password_hash,platform_admin,active)"
            + " VALUES('a','a','x',FALSE,TRUE)");
    sql.update("INSERT INTO organization(id,name,root_node_id) VALUES('o','机构','n')");
    sql.update(
        "INSERT INTO org_member(id,org_id,account_id,name,active) VALUES('m','o','a','人员',TRUE)");
    sql.update(
        "INSERT INTO resource(id,org_id,type,stage,available)"
            + " VALUES('p','o','PAPER','BUSINESS',TRUE)");
    sql.update(
        "INSERT INTO"
            + " paper(id,org_id,owner_member_id,title,state,revision,structure_json,selections_json,max_score)"
            + " VALUES('p','o','m','旧框架','COMPLETED',7,'{\"sources\":[],\"sections\":[]}','{}',0)");
    Flyway.configure().dataSource(data).load().migrate();
    assertEquals("DRAFT", sql.queryForObject("SELECT state FROM paper WHERE id='p'", String.class));
    assertEquals(8, sql.queryForObject("SELECT revision FROM paper WHERE id='p'", Integer.class));
    assertEquals(0, sql.queryForObject("SELECT COUNT(*) FROM paper_snapshot", Integer.class));
  }
}
