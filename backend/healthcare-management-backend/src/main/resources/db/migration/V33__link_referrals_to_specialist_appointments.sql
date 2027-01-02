ALTER TABLE referrals
    ADD COLUMN specialist_appointment_id BIGINT,
    ADD CONSTRAINT uq_referral_specialist_appointment UNIQUE (specialist_appointment_id),
    ADD CONSTRAINT fk_referral_specialist_appointment
        FOREIGN KEY (specialist_appointment_id) REFERENCES appointments (id);
