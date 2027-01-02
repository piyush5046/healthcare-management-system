package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.sql.DriverManager;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:migration_test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class DatabaseMigrationIntegrationTest extends DatabaseTestSupport {
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired(required = false) Flyway flyway;

    @Test
    void doctorReverificationMigrationPreservesOtherAccountStatuses() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:doctor_reverification;MODE=MySQL")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE user_accounts (id INT PRIMARY KEY, role VARCHAR(20), email_verified BOOLEAN)");
                statement.execute("INSERT INTO user_accounts VALUES " +
                        "(1,'DOCTOR',TRUE),(2,'DOCTOR',FALSE),(3,'PATIENT',TRUE),(4,'PATIENT',FALSE),(5,'ADMIN',TRUE)");
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(
                    "db/migration/V37__reverify_doctor_email.sql"));
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT email_verified FROM user_accounts ORDER BY id")) {
                for (boolean expected : List.of(false, false, true, false, true)) {
                    org.junit.jupiter.api.Assertions.assertTrue(result.next());
                    assertEquals(expected, result.getBoolean(1));
                }
                org.junit.jupiter.api.Assertions.assertFalse(result.next());
            }
        }
    }

    @Test
    void doctorInvitationMigrationKeepsExistingAccountsActive() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:doctor_invitation_migration;MODE=MySQL")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE user_accounts (id BIGINT PRIMARY KEY, role VARCHAR(20))");
                statement.execute("CREATE TABLE doctors (id BIGINT PRIMARY KEY)");
                statement.execute("INSERT INTO user_accounts VALUES (1,'DOCTOR'),(2,'PATIENT'),(3,'ADMIN')");
                statement.execute("INSERT INTO doctors VALUES (1)");
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(
                    "db/migration/V38__doctor_invitations.sql"));
            try (var statement = connection.createStatement()) {
                statement.execute("INSERT INTO doctor_invitations (doctor_id,token_hash,sent_at,expires_at) "
                        + "VALUES (1,'old-hash',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(
                    "db/migration/V39__doctor_invitation_delivery.sql"));
            try (var statement = connection.createStatement()) {
                statement.execute("UPDATE doctor_invitations SET delivery_status='QUEUED' WHERE doctor_id=1");
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(
                    "db/migration/V40__durable_doctor_invitation_outbox.sql"));
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery(
                         "SELECT delivery_status, encrypted_token, delivery_attempts FROM doctor_invitations WHERE doctor_id=1")) {
                org.junit.jupiter.api.Assertions.assertTrue(result.next());
                assertEquals("UNKNOWN", result.getString(1));
                assertEquals(null, result.getString(2));
                assertEquals(0, result.getInt(3));
            }
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT account_active FROM user_accounts ORDER BY id")) {
                for (int i = 0; i < 3; i++) {
                    org.junit.jupiter.api.Assertions.assertTrue(result.next());
                    org.junit.jupiter.api.Assertions.assertTrue(result.getBoolean(1));
                }
                org.junit.jupiter.api.Assertions.assertFalse(result.next());
            }
        }
    }

    @Test
    void upgradesLegacySchemaWithoutLosingData() {
        Assumptions.assumeTrue(System.getenv("HEALTHCARE_MYSQL_TEST_URL") != null);
        assertEquals(40, flyway.info().applied().length);

        jdbc.update("INSERT INTO user_accounts (id,email,password_hash,role) VALUES (1,'patient@example.test','demo','PATIENT')");
        jdbc.update("INSERT INTO user_accounts (id,email,password_hash,role) VALUES (2,'doctor@example.test','demo','DOCTOR')");
        jdbc.update("INSERT INTO user_accounts (id,email,password_hash,role) VALUES (3,'admin@example.test','demo','ADMIN')");
        jdbc.update("INSERT INTO doctors (id,name,specialization,user_id) VALUES (1,'Demo Doctor','General',2)");
        jdbc.execute("DROP TABLE doctor_invitations");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN account_active");
        jdbc.update("DELETE FROM flyway_schema_history WHERE version IN ('37','38','39','40')");
        assertEquals(4, flyway.migrate().migrationsExecuted);
        assertEquals(Boolean.FALSE, jdbc.queryForObject("SELECT email_verified FROM user_accounts WHERE id=2", Boolean.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT email_verified FROM user_accounts WHERE id=1", Boolean.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT email_verified FROM user_accounts WHERE id=3", Boolean.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT account_active FROM user_accounts WHERE id=2", Boolean.class));
        for (String status : List.of("WAITING", "NOTIFIED", "OFFERED", "BOOKED", "EXPIRED", "CLOSED", "WITHDRAWN")) {
            jdbc.update("INSERT INTO appointment_waitlist (patient_id,doctor_id,starts_at,status,created_at) " +
                    "VALUES (1,1,'2030-01-01 09:00:00',?,NOW())", status);
            assertEquals(status, jdbc.queryForObject("SELECT status FROM appointment_waitlist", String.class));
            jdbc.update("DELETE FROM appointment_waitlist");
        }
        UncategorizedSQLException invalidStatus = assertThrows(UncategorizedSQLException.class, () -> jdbc.update(
                "INSERT INTO appointment_waitlist (patient_id,doctor_id,starts_at,status,created_at) " +
                        "VALUES (1,1,'2030-01-01 09:00:00','INVALID',NOW())"));
        assertEquals(3819, invalidStatus.getSQLException().getErrorCode());
        jdbc.update("INSERT INTO appointments (id,starts_at,status,doctor_id,patient_id) " +
                "VALUES (1,'2030-01-01 09:00:00','CONFIRMED',1,1)");
        for (String status : List.of("SCHEDULED", "CONFIRMED", "IN_PROGRESS", "COMPLETED", "CANCELLED", "NO_SHOW")) {
            jdbc.update("UPDATE appointments SET status=? WHERE id=1", status);
            assertEquals(status, jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        }
        jdbc.update("UPDATE appointments SET status='CONFIRMED' WHERE id=1");
        jdbc.update("INSERT INTO notifications (id,user_id,type,resource_id,created_at) " +
                "VALUES (1,1,'APPOINTMENT_BOOKED',1,NOW())");
        List<String> types = List.of("APPOINTMENT_BOOKED", "APPOINTMENT_STATUS_CHANGED", "PRESCRIPTION_ADDED",
                "NOTE_ADDED", "INVOICE_ISSUED", "INVOICE_MARKED_PAID", "APPOINTMENT_TIME_OFF_CONFLICT",
                "APPOINTMENT_RESCHEDULED", "RESCHEDULE_REQUESTED", "RESCHEDULE_REQUEST_ACCEPTED",
                "RESCHEDULE_REQUEST_DECLINED", "RESCHEDULE_REQUEST_WITHDRAWN",
                "APPOINTMENT_REMINDER_24_HOURS", "APPOINTMENT_REMINDER_1_HOUR", "WAITLIST_SLOT_AVAILABLE",
                "VISIT_SUMMARY_AVAILABLE", "VISIT_FOLLOW_UP_REMINDER", "LAB_RESULT_AVAILABLE",
                "FOLLOW_UP_TASK_ASSIGNED", "FOLLOW_UP_TASK_DUE", "FOLLOW_UP_TASK_COMPLETED",
                "FOLLOW_UP_TASK_HELP_REQUESTED", "FOLLOW_UP_TASK_REOPENED",
                "PRESCRIPTION_REFILL_REQUESTED", "PRESCRIPTION_REFILL_APPROVED",
                "PRESCRIPTION_REFILL_DECLINED", "PRE_VISIT_INTAKE_AVAILABLE",
                "LAB_RESULT_FOLLOW_UP_REQUESTED", "LAB_RESULT_FOLLOW_UP_RESPONDED",
                "REFERRAL_CREATED", "REFERRAL_STATUS_CHANGED", "PREVENTIVE_CARE_ADDED",
                "PREVENTIVE_CARE_STATUS_CHANGED", "MEDICATION_DOSE_REPORTED", "MEDICATION_DOSE_REVIEWED",
                "MED_RECONCILIATION_REPORTED", "MED_RECONCILIATION_REVIEWED",
                "ALLERGY_REPORT_SUBMITTED", "ALLERGY_REPORT_REVIEWED", "REFERRAL_OUTCOME_AVAILABLE",
                "FHIR_SHARE_ACCESSED");
        for (String type : types) {
            jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (1,?,1,NOW())", type);
        }
        assertNotificationRejected("INVALID");
        jdbc.update("DELETE FROM notifications WHERE id <> 1");
        jdbc.execute("ALTER TABLE notifications DROP CHECK chk_notification_type, " +
                "ADD CONSTRAINT chk_notification_type CHECK (type IN ('APPOINTMENT_BOOKED'))");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN reminder_in_app_24_hours, " +
                "DROP COLUMN reminder_email_24_hours, DROP COLUMN reminder_in_app_1_hour, " +
                "DROP COLUMN reminder_email_1_hour");
        jdbc.update("DELETE FROM flyway_schema_history WHERE version IN " +
                "('5','6','7','8','9','10','11','12','13','14','15','16','17','18','19','20','21','22','23','24','25','26','27','28','29','30','31','32','33','34','35','36','37','38','39','40')");
        jdbc.execute("DROP TABLE doctor_invitations");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN account_active");
        jdbc.execute("ALTER TABLE appointments DROP INDEX idx_appointment_waiting_room, " +
                "DROP COLUMN checked_in_at");
        jdbc.execute("DROP TABLE pre_visit_intakes");
        jdbc.execute("DROP TABLE prescription_refill_requests");
        jdbc.execute("DROP TABLE follow_up_tasks");
        jdbc.execute("DROP TABLE lab_result_follow_up_requests");
        jdbc.execute("DROP TABLE preventive_care_items");
        jdbc.execute("DROP TABLE medication_dose_events");
        jdbc.execute("DROP TABLE medication_reconciliation_events");
        jdbc.execute("DROP TABLE allergy_reconciliation_events");
        jdbc.execute("DROP TABLE referrals");
        jdbc.execute("DROP TABLE lab_orders");
        jdbc.execute("DROP TABLE visit_summaries");
        jdbc.execute("DROP TABLE patient_fhir_share_access_events");
        jdbc.execute("DROP TABLE patient_fhir_shares");
        jdbc.execute("DROP TABLE patient_medical_history_access_grants");
        jdbc.execute("DROP TABLE appointment_waitlist");
        jdbc.execute("DROP TABLE doctor_reviews");
        jdbc.execute("DROP TABLE patient_medical_histories");
        jdbc.execute("DROP TABLE password_reset_tokens");
        jdbc.execute("DROP TABLE email_verification_tokens");
        jdbc.execute("DROP TABLE refresh_tokens");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN token_version");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN email_verified");
        jdbc.execute("ALTER TABLE appointments MODIFY COLUMN status " +
                "ENUM('SCHEDULED','CONFIRMED','COMPLETED','CANCELLED') NOT NULL");
        assertNotificationRejected("APPOINTMENT_REMINDER_24_HOURS");
        assertEquals(36, flyway.migrate().migrationsExecuted);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='doctor_reviews'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='doctor_reviews' AND column_name='hidden'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='doctor_reviews' AND column_name='doctor_response'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='doctor_reviews' AND column_name='doctor_response_at'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_medical_histories'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='password_reset_tokens'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='email_verification_tokens'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='refresh_tokens'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_medical_history_access_grants'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_shares'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_share_access_events'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_share_access_sessions'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_shares' AND column_name='recipient_email'",
                Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_shares' " +
                "AND column_name='verification_code_hash'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='visit_summaries'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='lab_orders'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='follow_up_tasks'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='prescription_refill_requests'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='pre_visit_intakes'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='referrals'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='scheduled_at'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='completed_at'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='outcome_summary'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='preventive_care_items'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='medication_reconciliation_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='allergy_reconciliation_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events' AND column_name='reviewed_at'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events' AND column_name='review_note'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='lab_result_follow_up_requests'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='lab_orders' AND column_name='patient_reviewed_at'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='user_accounts' AND column_name='email_verified'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='appointments' AND column_name='checked_in_at'",
                Integer.class));
        assertEquals(0L, jdbc.queryForObject("SELECT token_version FROM user_accounts WHERE id=1", Long.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT email_verified FROM user_accounts WHERE id=1", Boolean.class));
        assertEquals(Boolean.FALSE, jdbc.queryForObject("SELECT email_verified FROM user_accounts WHERE id=2", Boolean.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT account_active FROM user_accounts WHERE id=2", Boolean.class));
        assertEquals("CONFIRMED", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='NO_SHOW' WHERE id=1");
        assertEquals("NO_SHOW", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='IN_PROGRESS' WHERE id=1");
        assertEquals("IN_PROGRESS", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='CONFIRMED' WHERE id=1");
        for (String type : types) {
            jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (1,?,1,NOW())", type);
        }
        assertNotificationRejected("INVALID");
        jdbc.update("DELETE FROM notifications WHERE id <> 1");
        jdbc.execute("DROP TABLE doctor_invitations");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN account_active");
        jdbc.execute("DROP TABLE pre_visit_intakes");
        jdbc.execute("DROP TABLE prescription_refill_requests");
        jdbc.execute("DROP TABLE follow_up_tasks");
        jdbc.execute("DROP TABLE lab_result_follow_up_requests");
        jdbc.execute("DROP TABLE preventive_care_items");
        jdbc.execute("DROP TABLE medication_dose_events");
        jdbc.execute("DROP TABLE medication_reconciliation_events");
        jdbc.execute("DROP TABLE allergy_reconciliation_events");
        jdbc.execute("DROP TABLE referrals");
        jdbc.execute("DROP TABLE lab_orders");
        jdbc.execute("DROP TABLE visit_summaries");
        jdbc.execute("DROP TABLE appointment_waitlist");
        jdbc.execute("DROP TABLE appointment_reschedule_requests");
        jdbc.execute("DROP TABLE appointment_reschedules");
        jdbc.execute("DROP TABLE appointment_reminders");
        jdbc.execute("DROP TABLE doctor_reviews");
        jdbc.execute("DROP TABLE patient_medical_histories");
        jdbc.execute("DROP TABLE password_reset_tokens");
        jdbc.execute("DROP TABLE email_verification_tokens");
        jdbc.execute("DROP TABLE refresh_tokens");
        jdbc.execute("DROP TABLE patient_fhir_share_access_events");
        jdbc.execute("DROP TABLE patient_fhir_shares");
        jdbc.execute("DROP TABLE patient_medical_history_access_grants");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN token_version");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN email_verified");
        jdbc.execute("ALTER TABLE user_accounts DROP COLUMN reminder_in_app_24_hours, " +
                "DROP COLUMN reminder_email_24_hours, DROP COLUMN reminder_in_app_1_hour, " +
                "DROP COLUMN reminder_email_1_hour");
        jdbc.execute("ALTER TABLE appointments DROP INDEX idx_appointment_waiting_room, " +
                "DROP COLUMN checked_in_at");
        jdbc.execute("ALTER TABLE appointments DROP INDEX idx_appointment_reminder_due");
        jdbc.execute("ALTER TABLE doctors DROP COLUMN timezone_id");
        jdbc.execute("ALTER TABLE notifications DROP CHECK chk_notification_type");
        jdbc.execute("ALTER TABLE notifications MODIFY COLUMN type " +
                "ENUM('APPOINTMENT_BOOKED','APPOINTMENT_STATUS_CHANGED','PRESCRIPTION_ADDED','NOTE_ADDED'," +
                "'INVOICE_ISSUED','INVOICE_MARKED_PAID') NOT NULL");
        jdbc.execute("ALTER TABLE appointments MODIFY COLUMN status " +
                "ENUM('SCHEDULED','CONFIRMED','COMPLETED','CANCELLED') NOT NULL");
        jdbc.execute("DROP TABLE flyway_schema_history");

        Flyway withoutBaseline = Flyway.configure().dataSource(dataSource).baselineVersion("0").load();
        assertThrows(FlywayException.class, withoutBaseline::migrate);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM appointments WHERE id=1", Integer.class));

        Flyway upgrade = Flyway.configure().dataSource(dataSource).baselineVersion("0")
                .baselineOnMigrate(true).load();
        assertEquals(40, upgrade.migrate().migrationsExecuted);
        assertEquals(0, upgrade.migrate().migrationsExecuted);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='lab_orders'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='prescription_refill_requests'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_shares'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_share_access_events'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='patient_fhir_share_access_sessions'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='pre_visit_intakes'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='referrals'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='scheduled_at'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='completed_at'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='outcome_summary'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='referrals' AND column_name='specialist_appointment_id'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='preventive_care_items'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='medication_reconciliation_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='allergy_reconciliation_events'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events' AND column_name='reviewed_at'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='medication_dose_events' AND column_name='review_note'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=DATABASE() AND table_name='lab_result_follow_up_requests'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='lab_orders' AND column_name='patient_reviewed_at'",
                Integer.class));
        assertEquals("CONFIRMED", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='NO_SHOW' WHERE id=1");
        assertEquals("NO_SHOW", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='IN_PROGRESS' WHERE id=1");
        assertEquals("IN_PROGRESS", jdbc.queryForObject("SELECT status FROM appointments WHERE id=1", String.class));
        jdbc.update("UPDATE appointments SET status='CONFIRMED' WHERE id=1");
        assertEquals("UTC", jdbc.queryForObject("SELECT timezone_id FROM doctors WHERE id=1", String.class));
        assertEquals("APPOINTMENT_BOOKED", jdbc.queryForObject("SELECT type FROM notifications WHERE id=1", String.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.table_constraints " +
                "WHERE table_schema=DATABASE() AND table_name='notifications' " +
                "AND constraint_name='chk_notification_type' AND constraint_type='CHECK'", Integer.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT reminder_in_app_24_hours FROM user_accounts WHERE id=1", Boolean.class));
        assertEquals(Boolean.FALSE, jdbc.queryForObject("SELECT reminder_email_24_hours FROM user_accounts WHERE id=1", Boolean.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM appointment_reschedules", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM appointment_reschedule_requests", Integer.class));
        for (String type : List.of("APPOINTMENT_TIME_OFF_CONFLICT", "APPOINTMENT_RESCHEDULED",
                "RESCHEDULE_REQUESTED", "RESCHEDULE_REQUEST_ACCEPTED",
                "RESCHEDULE_REQUEST_DECLINED", "RESCHEDULE_REQUEST_WITHDRAWN",
                "APPOINTMENT_REMINDER_24_HOURS", "APPOINTMENT_REMINDER_1_HOUR",
                "WAITLIST_SLOT_AVAILABLE", "VISIT_SUMMARY_AVAILABLE", "VISIT_FOLLOW_UP_REMINDER",
                "LAB_RESULT_AVAILABLE", "PRESCRIPTION_REFILL_REQUESTED",
                "PRESCRIPTION_REFILL_APPROVED", "PRESCRIPTION_REFILL_DECLINED",
                "PRE_VISIT_INTAKE_AVAILABLE", "LAB_RESULT_FOLLOW_UP_REQUESTED",
                "LAB_RESULT_FOLLOW_UP_RESPONDED", "REFERRAL_CREATED",
                "REFERRAL_STATUS_CHANGED", "PREVENTIVE_CARE_ADDED",
                "PREVENTIVE_CARE_STATUS_CHANGED", "MEDICATION_DOSE_REPORTED", "MEDICATION_DOSE_REVIEWED",
                "MED_RECONCILIATION_REPORTED", "MED_RECONCILIATION_REVIEWED",
                "ALLERGY_REPORT_SUBMITTED", "ALLERGY_REPORT_REVIEWED", "REFERRAL_OUTCOME_AVAILABLE",
                "FHIR_SHARE_ACCESSED")) {
            jdbc.update("INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (1,?,1,NOW())", type);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE type=?", Integer.class, type));
        }

        jdbc.update("DELETE FROM notifications WHERE id <> 1");
        jdbc.execute("ALTER TABLE notifications MODIFY COLUMN type " +
                "ENUM('APPOINTMENT_BOOKED','UNSUPPORTED_NOTIFICATION_TYPE_OVER_32_CHARS') NOT NULL");
        jdbc.execute("DROP TABLE flyway_schema_history");
        Flyway unsupported = Flyway.configure().dataSource(dataSource).baselineVersion("0")
                .baselineOnMigrate(true).load();
        assertThrows(FlywayException.class, unsupported::migrate);
        assertEquals("APPOINTMENT_BOOKED", jdbc.queryForObject("SELECT type FROM notifications WHERE id=1", String.class));
        assertEquals("enum", jdbc.queryForObject("SELECT DATA_TYPE FROM information_schema.columns " +
                "WHERE table_schema=DATABASE() AND table_name='notifications' AND column_name='type'", String.class));
    }

    private void assertNotificationRejected(String type) {
        UncategorizedSQLException exception = assertThrows(UncategorizedSQLException.class, () -> jdbc.update(
                "INSERT INTO notifications (user_id,type,resource_id,created_at) VALUES (1,?,1,NOW())", type));
        assertEquals(3819, exception.getSQLException().getErrorCode());
    }
}
