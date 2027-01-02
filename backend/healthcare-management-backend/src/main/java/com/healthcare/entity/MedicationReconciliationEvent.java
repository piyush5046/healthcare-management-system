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
@Table(name = "medication_reconciliation_events",
        indexes = {
                @Index(name = "idx_med_reconciliation_prescription", columnList = "prescription_id,reported_at,id")
        })
public class MedicationReconciliationEvent {
    public enum PatientStatus { TAKING, STOPPED, UNSURE }
    public enum ClinicianDecision { CONFIRMED_CURRENT, CONFIRMED_STOPPED, FOLLOW_UP_REQUIRED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private Prescription prescription;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "patient_status", nullable = false, length = 12, updatable = false)
    private PatientStatus patientStatus;
    @Column(name = "patient_note", length = 500, updatable = false)
    private String patientNote;
    @Column(name = "reported_at", nullable = false, updatable = false)
    private Instant reportedAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "clinician_decision", length = 20)
    private ClinicianDecision clinicianDecision;
    @Column(name = "clinician_note", length = 500)
    private String clinicianNote;
    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected MedicationReconciliationEvent() { }

    public MedicationReconciliationEvent(Prescription prescription, PatientStatus patientStatus,
                                         String patientNote, Instant reportedAt) {
        this.prescription = prescription;
        this.patientStatus = patientStatus;
        this.patientNote = patientNote;
        this.reportedAt = reportedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() { return id; }
    public Prescription getPrescription() { return prescription; }
    public PatientStatus getPatientStatus() { return patientStatus; }
    public String getPatientNote() { return patientNote; }
    public Instant getReportedAt() { return reportedAt; }
    public ClinicianDecision getClinicianDecision() { return clinicianDecision; }
    public String getClinicianNote() { return clinicianNote; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void review(ClinicianDecision decision, String note, Instant reviewedAt) {
        this.clinicianDecision = decision;
        this.clinicianNote = note;
        this.reviewedAt = reviewedAt.truncatedTo(ChronoUnit.MICROS);
    }
}
