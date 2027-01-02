CREATE TABLE allergy_reconciliation_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    report_type VARCHAR(12) NOT NULL,
    allergen VARCHAR(200) NOT NULL,
    patient_details VARCHAR(500),
    allergies_at_report VARCHAR(2000),
    reported_at DATETIME(6) NOT NULL,
    clinician_decision VARCHAR(20),
    clinician_note VARCHAR(500),
    clinician_confirmed_allergies VARCHAR(2000),
    reviewed_at DATETIME(6),
    INDEX idx_allergy_reconciliation_patient (patient_id, reported_at, id),
    INDEX idx_allergy_reconciliation_doctor (doctor_id, patient_id, reported_at, id),
    CONSTRAINT chk_allergy_report_type CHECK (report_type IN ('MISSING', 'CORRECTION', 'UNSURE')),
    CONSTRAINT chk_allergy_clinician_decision CHECK (
        clinician_decision IS NULL OR
        clinician_decision IN ('CONFIRMED', 'NOT_CONFIRMED', 'FOLLOW_UP_REQUIRED')
    ),
    CONSTRAINT chk_allergy_confirmed_list CHECK (
        clinician_decision = 'CONFIRMED' OR clinician_confirmed_allergies IS NULL
    ),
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
        ''WAITLIST_SLOT_AVAILABLE'', ''VISIT_SUMMARY_AVAILABLE'', ''VISIT_FOLLOW_UP_REMINDER'',
        ''LAB_RESULT_AVAILABLE'', ''FOLLOW_UP_TASK_ASSIGNED'', ''FOLLOW_UP_TASK_DUE'',
        ''FOLLOW_UP_TASK_COMPLETED'', ''FOLLOW_UP_TASK_HELP_REQUESTED'', ''FOLLOW_UP_TASK_REOPENED'',
        ''PRESCRIPTION_REFILL_REQUESTED'', ''PRESCRIPTION_REFILL_APPROVED'', ''PRESCRIPTION_REFILL_DECLINED'',
        ''PRE_VISIT_INTAKE_AVAILABLE'', ''LAB_RESULT_FOLLOW_UP_REQUESTED'', ''LAB_RESULT_FOLLOW_UP_RESPONDED'',
        ''REFERRAL_CREATED'', ''REFERRAL_STATUS_CHANGED'', ''PREVENTIVE_CARE_ADDED'',
        ''PREVENTIVE_CARE_STATUS_CHANGED'', ''MEDICATION_DOSE_REPORTED'', ''MEDICATION_DOSE_REVIEWED'',
        ''MED_RECONCILIATION_REPORTED'', ''MED_RECONCILIATION_REVIEWED'',
        ''ALLERGY_REPORT_SUBMITTED'', ''ALLERGY_REPORT_REVIEWED''
    ))',
    'DO 0');
PREPARE notification_type_upgrade FROM @notification_type_upgrade;
EXECUTE notification_type_upgrade;
DEALLOCATE PREPARE notification_type_upgrade;
