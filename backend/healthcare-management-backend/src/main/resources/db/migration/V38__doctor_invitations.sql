ALTER TABLE user_accounts ADD COLUMN account_active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE doctor_invitations (
    doctor_id BIGINT NOT NULL PRIMARY KEY,
    token_hash VARCHAR(64) UNIQUE,
    sent_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6),
    CONSTRAINT fk_doctor_invitation_doctor FOREIGN KEY (doctor_id) REFERENCES doctors(id)
) ENGINE=InnoDB;
