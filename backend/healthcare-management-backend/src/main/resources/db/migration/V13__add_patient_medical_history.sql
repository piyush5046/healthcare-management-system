CREATE TABLE patient_medical_histories (
    user_id BIGINT NOT NULL PRIMARY KEY,
    allergies VARCHAR(2000),
    conditions VARCHAR(2000),
    CONSTRAINT fk_patient_medical_history_user
        FOREIGN KEY (user_id) REFERENCES user_accounts(id) ON DELETE CASCADE
) ENGINE=InnoDB;
