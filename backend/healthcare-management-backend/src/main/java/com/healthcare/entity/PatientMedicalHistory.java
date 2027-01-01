package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "patient_medical_histories")
public class PatientMedicalHistory {
    @Id
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id")
    private UserAccount user;

    @Column(length = 2000)
    private String allergies;

    @Column(length = 2000)
    private String conditions;

    protected PatientMedicalHistory() { }

    public PatientMedicalHistory(UserAccount user) {
        this.user = user;
    }

    public Long getId() { return id; }
    public UserAccount getUser() { return user; }
    public String getAllergies() { return allergies; }
    public String getConditions() { return conditions; }

    public void update(String allergies, String conditions) {
        this.allergies = allergies;
        this.conditions = conditions;
    }
}
