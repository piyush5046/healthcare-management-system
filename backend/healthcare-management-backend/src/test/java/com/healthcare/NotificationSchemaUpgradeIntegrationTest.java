package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.healthcare.config.NotificationSchemaUpgrade;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:notification_upgrade_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class NotificationSchemaUpgradeIntegrationTest extends DatabaseTestSupport {
    @Autowired JdbcTemplate jdbc;
    @Autowired NotificationSchemaUpgrade upgrade;

    @Test
    void upgradesLegacyEnumWithoutLosingNotifications() throws Exception {
        Assumptions.assumeTrue(System.getenv("HEALTHCARE_MYSQL_TEST_URL") != null);
        jdbc.execute("ALTER TABLE notifications MODIFY COLUMN type " +
                "ENUM('APPOINTMENT_BOOKED','APPOINTMENT_STATUS_CHANGED','PRESCRIPTION_ADDED','NOTE_ADDED'," +
                "'INVOICE_ISSUED','INVOICE_MARKED_PAID') NOT NULL");
        jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (123,'APPOINTMENT_BOOKED',456,NOW())");
        upgrade.run(null);
        upgrade.run(null);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE type='APPOINTMENT_BOOKED'", Integer.class));
        jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (123,'APPOINTMENT_TIME_OFF_CONFLICT',456,NOW())");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE type='APPOINTMENT_TIME_OFF_CONFLICT'", Integer.class));
        jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (123,'APPOINTMENT_RESCHEDULED',456,NOW())");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE type='APPOINTMENT_RESCHEDULED'", Integer.class));
        for (String type : java.util.List.of("RESCHEDULE_REQUESTED", "RESCHEDULE_REQUEST_ACCEPTED",
                "RESCHEDULE_REQUEST_DECLINED", "RESCHEDULE_REQUEST_WITHDRAWN")) {
            jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (123,?,456,NOW())", type);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE type=?", Integer.class, type));
        }
    }
}
