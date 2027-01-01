package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V5__upgrade_reminder_notification_types extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        try (Statement statement = connection.createStatement();
             ResultSet constraints = statement.executeQuery(
                     "SELECT CONSTRAINT_NAME FROM information_schema.table_constraints " +
                             "WHERE table_schema = DATABASE() AND table_name = 'notifications' " +
                             "AND constraint_name = 'chk_notification_type' AND constraint_type = 'CHECK'")) {
            if (!constraints.next()) return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE notifications DROP CHECK chk_notification_type, " +
                    "ADD CONSTRAINT chk_notification_type CHECK (type IN (" +
                    "'APPOINTMENT_BOOKED', 'APPOINTMENT_STATUS_CHANGED', 'PRESCRIPTION_ADDED', 'NOTE_ADDED', " +
                    "'INVOICE_ISSUED', 'INVOICE_MARKED_PAID', 'APPOINTMENT_TIME_OFF_CONFLICT', 'APPOINTMENT_RESCHEDULED', " +
                    "'RESCHEDULE_REQUESTED', 'RESCHEDULE_REQUEST_ACCEPTED', 'RESCHEDULE_REQUEST_DECLINED', " +
                    "'RESCHEDULE_REQUEST_WITHDRAWN', 'APPOINTMENT_REMINDER_24_HOURS', 'APPOINTMENT_REMINDER_1_HOUR'))");
        }
    }
}
