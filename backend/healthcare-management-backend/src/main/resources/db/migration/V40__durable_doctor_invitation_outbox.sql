ALTER TABLE doctor_invitations ADD COLUMN encrypted_token VARCHAR(256);
ALTER TABLE doctor_invitations ADD COLUMN delivery_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE doctor_invitations ADD COLUMN last_attempt_at DATETIME(6);
ALTER TABLE doctor_invitations ADD COLUMN next_attempt_at DATETIME(6);
ALTER TABLE doctor_invitations ADD COLUMN delivery_lease_id VARCHAR(36);
ALTER TABLE doctor_invitations ADD COLUMN delivery_lease_until DATETIME(6);
ALTER TABLE doctor_invitations ADD COLUMN delivery_error VARCHAR(24);

UPDATE doctor_invitations SET delivery_status = 'UNKNOWN' WHERE delivery_status = 'QUEUED';

CREATE INDEX idx_invitation_delivery_due
    ON doctor_invitations (delivery_status, next_attempt_at, delivery_lease_until);
