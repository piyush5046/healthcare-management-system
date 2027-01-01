CREATE TABLE lab_orders (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    appointment_id BIGINT NOT NULL,
    test_name VARCHAR(200) NOT NULL,
    instructions VARCHAR(1000),
    result_text TEXT,
    ordered_at DATETIME(6) NOT NULL,
    resulted_at DATETIME(6),
    INDEX idx_lab_order_appointment_ordered (appointment_id, ordered_at, id),
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;

SET @notification_type_constraint_exists = (
    SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE table_schema = DATABASE() AND table_name = 'notifications'
      AND constraint_name = 'chk_notification_type' AND constraint_type = 'CHECK'
);
SET @notification_type_upgrade = IF(@notification_type_constraint_exists > 0,
    'ALTER TABLE notifications DROP CHECK chk_notification_type, ADD CONSTRAINT chk_notification_type CHECK (type IN (
        ''APPOINTMENT_BOOKED'', ''APPOINTMENT_STATUS_CHANGED'', ''PRESCRIPTION_ADDED'', ''NOTE_ADDED'',
        ''INVOICE_ISSUED'', ''INVOICE_MARKED_PAID'', ''APPOINTMENT_TIME_OFF_CONFLICT'', ''APPOINTMENT_RESCHEDULED'',
        ''RESCHEDULE_REQUESTED'', ''RESCHEDULE_REQUEST_ACCEPTED'', ''RESCHEDULE_REQUEST_DECLINED'',
        ''RESCHEDULE_REQUEST_WITHDRAWN'', ''APPOINTMENT_REMINDER_24_HOURS'', ''APPOINTMENT_REMINDER_1_HOUR'',
        ''WAITLIST_SLOT_AVAILABLE'', ''VISIT_SUMMARY_AVAILABLE'', ''VISIT_FOLLOW_UP_REMINDER'',
        ''LAB_RESULT_AVAILABLE''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
