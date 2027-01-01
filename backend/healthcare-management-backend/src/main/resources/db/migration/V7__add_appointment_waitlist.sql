CREATE TABLE appointment_waitlist (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    notified_at DATETIME(6),
    UNIQUE KEY uq_waitlist_patient_slot (patient_id, doctor_id, starts_at),
    INDEX idx_waitlist_slot_status (doctor_id, starts_at, status),
    CONSTRAINT chk_waitlist_status CHECK (status IN ('WAITING', 'NOTIFIED', 'WITHDRAWN')),
    FOREIGN KEY (patient_id) REFERENCES user_accounts(id),
    FOREIGN KEY (doctor_id) REFERENCES doctors(id)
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
        ''WAITLIST_SLOT_AVAILABLE''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
