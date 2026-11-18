package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V13__nullable_member_account extends BaseJavaMigration {
  @Override
  public void migrate(Context context) throws Exception {
    var connection = context.getConnection();
    var mysql = "MySQL".equals(connection.getMetaData().getDatabaseProductName());
    try (var statement = connection.createStatement()) {
      statement.execute(
          mysql
              ? "ALTER TABLE org_member MODIFY account_id VARCHAR(36) NULL"
              : "ALTER TABLE org_member ALTER COLUMN account_id DROP NOT NULL");
    }
  }
}
