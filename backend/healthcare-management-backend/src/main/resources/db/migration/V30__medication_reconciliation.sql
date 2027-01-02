CREATE TABLE medication_reconciliation_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    prescription_id BIGINT NOT NULL,
    patient_status VARCHAR(12) NOT NULL,
    patient_note VARCHAR(500),
    reported_at DATETIME(6) NOT NULL,
    clinician_decision VARCHAR(20),
    clinician_note VARCHAR(500),
    reviewed_at DATETIME(6),
    INDEX idx_med_reconciliation_prescription (prescription_id, reported_at, id),
    CONSTRAINT chk_med_reconciliation_patient_status CHECK (patient_status IN ('TAKING', 'STOPPED', 'UNSURE')),
    CONSTRAINT chk_med_reconciliation_decision CHECK (
        clinician_decision IS NULL OR
        clinician_decision IN ('CONFIRMED_CURRENT', 'CONFIRMED_STOPPED', 'FOLLOW_UP_REQUIRED')
    ),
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
        ''PRESCRIPTION_REFILL_REQUESTED'', ''PRESCRIPTION_REFILL_APPROVED'', ''PRESCRIPTION_REFILL_DECLINED'',
        ''PRE_VISIT_INTAKE_AVAILABLE'', ''LAB_RESULT_FOLLOW_UP_REQUESTED'', ''LAB_RESULT_FOLLOW_UP_RESPONDED'',
        ''REFERRAL_CREATED'', ''REFERRAL_STATUS_CHANGED'', ''PREVENTIVE_CARE_ADDED'',
        ''PREVENTIVE_CARE_STATUS_CHANGED'', ''MEDICATION_DOSE_REPORTED'', ''MEDICATION_DOSE_REVIEWED'',
        ''MED_RECONCILIATION_REPORTED'', ''MED_RECONCILIATION_REVIEWED''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
