CREATE TABLE prescription_refill_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    prescription_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    patient_note VARCHAR(500),
    doctor_note VARCHAR(500),
    requested_at DATETIME(6) NOT NULL,
    reviewed_at DATETIME(6),
    INDEX idx_refill_request_status_requested (status, requested_at, id),
    INDEX idx_refill_request_prescription (prescription_id, requested_at, id),
    CONSTRAINT chk_refill_request_status CHECK (status IN ('PENDING', 'APPROVED', 'DECLINED')),
    FOREIGN KEY (prescription_id) REFERENCES prescriptions(id)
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
        ''LAB_RESULT_AVAILABLE'', ''FOLLOW_UP_TASK_ASSIGNED'', ''FOLLOW_UP_TASK_DUE'',
        ''FOLLOW_UP_TASK_COMPLETED'', ''FOLLOW_UP_TASK_HELP_REQUESTED'', ''FOLLOW_UP_TASK_REOPENED'',
        ''PRESCRIPTION_REFILL_REQUESTED'', ''PRESCRIPTION_REFILL_APPROVED'', ''PRESCRIPTION_REFILL_DECLINED''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
