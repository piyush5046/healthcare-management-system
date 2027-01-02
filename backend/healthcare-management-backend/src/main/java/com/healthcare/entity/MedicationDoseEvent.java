package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "medication_dose_events",
        indexes = {
                @Index(name = "idx_medication_dose_patient", columnList = "prescription_id,logged_at,id")
        })
public class MedicationDoseEvent {
    public enum Status { TAKEN, MISSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private Prescription prescription;
    @Column(name = "logged_at", nullable = false, updatable = false)
    private Instant loggedAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 12)
    private Status status;
    @Column(name = "reviewed_at")
    private Instant reviewedAt;
    @Column(name = "review_note", length = 500)
    private String reviewNote;
    protected MedicationDoseEvent() { }

    public MedicationDoseEvent(Prescription prescription, Status status, Instant loggedAt) {
        this.prescription = prescription;
        this.status = status;
        this.loggedAt = loggedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() { return id; }
    public Prescription getPrescription() { return prescription; }
    public Instant getLoggedAt() { return loggedAt; }
    public Status getStatus() { return status; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewNote() { return reviewNote; }
    public void review(String note, Instant reviewedAt) {
        this.reviewNote = note;
        this.reviewedAt = reviewedAt.truncatedTo(ChronoUnit.MICROS);
    }
}
