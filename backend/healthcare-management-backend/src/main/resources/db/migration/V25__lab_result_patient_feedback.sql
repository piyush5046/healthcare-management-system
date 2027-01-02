ALTER TABLE lab_orders
    ADD COLUMN patient_reviewed_at DATETIME(6);

CREATE TABLE lab_result_follow_up_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    lab_order_id BIGINT NOT NULL,
    patient_message VARCHAR(1000),
    doctor_response VARCHAR(2000),
    status ENUM('PENDING', 'RESPONDED') NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    responded_at DATETIME(6),
    INDEX idx_lab_result_follow_up_order (lab_order_id, requested_at, id),
    INDEX idx_lab_result_follow_up_status (status, requested_at, id),
    FOREIGN KEY (lab_order_id) REFERENCES lab_orders(id)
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
        ''PRESCRIPTION_REFILL_REQUESTED'', ''PRESCRIPTION_REFILL_APPROVED'', ''PRESCRIPTION_REFILL_DECLINED'',
        ''PRE_VISIT_INTAKE_AVAILABLE'', ''LAB_RESULT_FOLLOW_UP_REQUESTED'', ''LAB_RESULT_FOLLOW_UP_RESPONDED''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
