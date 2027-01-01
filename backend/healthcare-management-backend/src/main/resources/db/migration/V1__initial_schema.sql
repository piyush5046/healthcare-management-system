CREATE TABLE IF NOT EXISTS user_accounts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS doctors (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    specialization VARCHAR(120) NOT NULL,
    user_id BIGINT NOT NULL UNIQUE,
    FOREIGN KEY (user_id) REFERENCES user_accounts(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS patient_profiles (
    user_id BIGINT NOT NULL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(30),
    FOREIGN KEY (user_id) REFERENCES user_accounts(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS appointments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    starts_at DATETIME(6) NOT NULL,
    status ENUM('SCHEDULED', 'CONFIRMED', 'COMPLETED', 'CANCELLED') NOT NULL,
    doctor_id BIGINT NOT NULL,
    patient_id BIGINT NOT NULL,
    INDEX idx_appointment_slot (doctor_id, starts_at),
    FOREIGN KEY (doctor_id) REFERENCES doctors(id),
    FOREIGN KEY (patient_id) REFERENCES user_accounts(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS appointment_reschedules (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NOT NULL,
    actor_role VARCHAR(20) NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    new_starts_at DATETIME(6) NOT NULL,
    previous_starts_at DATETIME(6) NOT NULL,
    appointment_id BIGINT NOT NULL,
    INDEX idx_reschedule_appointment (appointment_id, id),
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS appointment_reschedule_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    proposed_starts_at DATETIME(6) NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    resolved_at DATETIME(6),
    status VARCHAR(20) NOT NULL,
    appointment_id BIGINT NOT NULL,
    INDEX idx_reschedule_request_appointment (appointment_id, id),
    FOREIGN KEY (appointment_id) REFERENCES appointments(id),
    CONSTRAINT chk_reschedule_request_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'WITHDRAWN', 'CLOSED'))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS doctor_availability (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    day_of_week ENUM('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY') NOT NULL,
    end_minute INT NOT NULL,
    start_minute INT NOT NULL,
    doctor_id BIGINT NOT NULL,
    INDEX idx_availability_doctor_day (doctor_id, day_of_week),
    FOREIGN KEY (doctor_id) REFERENCES doctors(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS doctor_time_off (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    blocked_date DATE NOT NULL,
    end_minute INT NOT NULL,
    start_minute INT NOT NULL,
    doctor_id BIGINT NOT NULL,
    INDEX idx_time_off_doctor_date (doctor_id, blocked_date),
    FOREIGN KEY (doctor_id) REFERENCES doctors(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS invoices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    amount DECIMAL(10, 2) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    paid_at DATETIME(6),
    status ENUM('OPEN', 'PAID') NOT NULL,
    appointment_id BIGINT NOT NULL UNIQUE,
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS medical_notes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    content VARCHAR(2000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    appointment_id BIGINT NOT NULL,
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS prescriptions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dosage VARCHAR(200) NOT NULL,
    instructions VARCHAR(1000) NOT NULL,
    medication VARCHAR(200) NOT NULL,
    appointment_id BIGINT NOT NULL,
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    action VARCHAR(50) NOT NULL,
    actor_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    resource_id BIGINT NOT NULL,
    resource_type VARCHAR(30) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    created_at DATETIME(6) NOT NULL,
    read_at DATETIME(6),
    resource_id BIGINT NOT NULL,
    type VARCHAR(32) NOT NULL,
    user_id BIGINT NOT NULL,
    INDEX idx_notification_user (user_id, id),
    CONSTRAINT chk_notification_type CHECK (type IN (
        'APPOINTMENT_BOOKED', 'APPOINTMENT_STATUS_CHANGED', 'PRESCRIPTION_ADDED', 'NOTE_ADDED',
        'INVOICE_ISSUED', 'INVOICE_MARKED_PAID', 'APPOINTMENT_TIME_OFF_CONFLICT', 'APPOINTMENT_RESCHEDULED',
        'RESCHEDULE_REQUESTED', 'RESCHEDULE_REQUEST_ACCEPTED', 'RESCHEDULE_REQUEST_DECLINED',
        'RESCHEDULE_REQUEST_WITHDRAWN'
    ))
) ENGINE=InnoDB;
