CREATE TABLE patient_fhir_shares (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    categories VARCHAR(255) NOT NULL,
    from_date DATE,
    through_date DATE,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6),
    INDEX idx_patient_fhir_share_patient_created (patient_id, created_at),
    INDEX idx_patient_fhir_share_active (token_hash, revoked_at, expires_at),
    FOREIGN KEY (patient_id) REFERENCES user_accounts(id)
) ENGINE=InnoDB;

CREATE TABLE patient_fhir_share_access_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    share_id BIGINT NOT NULL,
    accessed_at DATETIME(6) NOT NULL,
    INDEX idx_fhir_share_access_share_time (share_id, accessed_at),
    FOREIGN KEY (share_id) REFERENCES patient_fhir_shares(id)
) ENGINE=InnoDB;
