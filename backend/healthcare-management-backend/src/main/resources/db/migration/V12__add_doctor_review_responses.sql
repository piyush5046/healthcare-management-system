ALTER TABLE doctor_reviews
    ADD COLUMN doctor_response VARCHAR(1000),
    ADD COLUMN doctor_response_at DATETIME(6);
