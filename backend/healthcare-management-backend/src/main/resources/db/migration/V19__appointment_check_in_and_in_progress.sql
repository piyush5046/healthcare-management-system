ALTER TABLE appointments
    ADD COLUMN checked_in_at DATETIME(6) NULL,
    MODIFY COLUMN status
        ENUM('SCHEDULED', 'CONFIRMED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'NO_SHOW') NOT NULL;

CREATE INDEX idx_appointment_waiting_room
    ON appointments (doctor_id, checked_in_at, status);
