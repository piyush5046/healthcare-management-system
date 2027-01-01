CREATE TABLE doctor_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    appointment_id BIGINT NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(1000),
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_doctor_review_appointment (appointment_id),
    CONSTRAINT chk_doctor_review_rating CHECK (rating BETWEEN 1 AND 5),
    FOREIGN KEY (appointment_id) REFERENCES appointments(id)
) ENGINE=InnoDB;
