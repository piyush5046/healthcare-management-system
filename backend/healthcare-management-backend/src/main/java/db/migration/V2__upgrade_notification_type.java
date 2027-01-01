package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V2__upgrade_notification_type extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        try (Statement statement = connection.createStatement();
             ResultSet column = statement.executeQuery(
                     "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, IS_NULLABLE, COLUMN_DEFAULT " +
                             "FROM information_schema.columns WHERE table_schema = DATABASE() " +
                             "AND table_name = 'notifications' AND column_name = 'type'")) {
            if (!column.next()) throw new IllegalStateException("Notification type column not found");
            String type = column.getString("DATA_TYPE");
            long length = column.getLong("CHARACTER_MAXIMUM_LENGTH");
            if (!"NO".equals(column.getString("IS_NULLABLE")) || column.getString("COLUMN_DEFAULT") != null
                    || ("enum".equalsIgnoreCase(type) && length > 32)
                    || ("varchar".equalsIgnoreCase(type) && length < 32)
                    || (!"enum".equalsIgnoreCase(type) && !"varchar".equalsIgnoreCase(type))) {
                throw new IllegalStateException("Notification type column requires a manual schema migration");
            }
            if (!"enum".equalsIgnoreCase(type)) return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE notifications MODIFY COLUMN type VARCHAR(32) NOT NULL");
        }
    }
}
