package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "patient_medical_history_access_grants")
public class PatientMedicalHistoryAccessGrant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private UserAccount patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false, updatable = false)
    private Doctor doctor;

    @Column(name = "granted_at", nullable = false, updatable = false)
    private Instant grantedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected PatientMedicalHistoryAccessGrant() { }

    public PatientMedicalHistoryAccessGrant(UserAccount patient, Doctor doctor, Instant grantedAt, Instant expiresAt) {
        this.patient = patient;
        this.doctor = doctor;
        this.grantedAt = grantedAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public Doctor getDoctor() { return doctor; }
    public Instant getGrantedAt() { return grantedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }

    public void revoke(Instant revokedAt) {
        if (this.revokedAt == null) this.revokedAt = revokedAt;
    }
}
