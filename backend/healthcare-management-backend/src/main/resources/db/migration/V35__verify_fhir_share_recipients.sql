ALTER TABLE patient_fhir_shares
    ADD COLUMN recipient_email VARCHAR(254),
    ADD COLUMN verification_code_hash VARCHAR(60),
    ADD COLUMN verification_code_expires_at DATETIME(6),
    ADD COLUMN verification_code_sent_at DATETIME(6),
    ADD COLUMN verification_send_count INT NOT NULL DEFAULT 0,
    ADD COLUMN verification_attempt_count INT NOT NULL DEFAULT 0;

UPDATE patient_fhir_shares fhir_share
JOIN user_accounts patient ON patient.id = fhir_share.patient_id
SET fhir_share.recipient_email = patient.email,
    fhir_share.revoked_at = COALESCE(fhir_share.revoked_at, CURRENT_TIMESTAMP(6));

ALTER TABLE patient_fhir_shares
    MODIFY COLUMN recipient_email VARCHAR(254) NOT NULL;

CREATE TABLE patient_fhir_share_access_sessions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    share_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    INDEX idx_fhir_share_session_active (token_hash, expires_at),
    FOREIGN KEY (share_id) REFERENCES patient_fhir_shares(id)
) ENGINE=InnoDB;
