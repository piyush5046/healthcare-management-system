ALTER TABLE doctor_invitations
    ADD COLUMN delivery_status VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN';
