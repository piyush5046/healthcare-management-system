CREATE INDEX idx_appointment_reminder_due ON appointments (status, starts_at);

CREATE TABLE appointment_reminders (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    appointment_id BIGINT NOT NULL,
    appointment_starts_at DATETIME(6) NOT NULL,
    lead_minutes INT NOT NULL,
    sent_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_appointment_reminder (appointment_id, appointment_starts_at, lead_minutes),
    CONSTRAINT chk_appointment_reminder_lead CHECK (lead_minutes IN (60, 1440)),
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;
