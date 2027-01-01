CREATE TABLE IF NOT EXISTS patient_medical_history_access_grants (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    granted_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6),
    INDEX idx_history_grant_patient (patient_id, granted_at),
    INDEX idx_history_grant_active (patient_id, doctor_id, revoked_at, expires_at),
    FOREIGN KEY (patient_id) REFERENCES user_accounts(id),
    FOREIGN KEY (doctor_id) REFERENCES doctors(id)
) ENGINE=InnoDB;
