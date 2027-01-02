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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "prescription_refill_requests", indexes = {
        @Index(name = "idx_refill_request_status_requested", columnList = "status,requested_at,id"),
        @Index(name = "idx_refill_request_prescription", columnList = "prescription_id,requested_at,id")
})
public class PrescriptionRefillRequest {
    public enum Status { PENDING, APPROVED, DECLINED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private Prescription prescription;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "patient_note", length = 500)
    private String patientNote;
    @Column(name = "doctor_note", length = 500)
    private String doctorNote;
    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;
    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected PrescriptionRefillRequest() { }

    public PrescriptionRefillRequest(Prescription prescription, String patientNote, Instant requestedAt) {
        this.prescription = prescription;
        this.patientNote = patientNote;
        this.requestedAt = requestedAt;
        this.status = Status.PENDING;
    }

    public Long getId() { return id; }
    public Prescription getPrescription() { return prescription; }
    public Status getStatus() { return status; }
    public String getPatientNote() { return patientNote; }
    public String getDoctorNote() { return doctorNote; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getReviewedAt() { return reviewedAt; }

    public void review(Status status, String doctorNote, Instant reviewedAt) {
        this.status = status;
        this.doctorNote = doctorNote;
        this.reviewedAt = reviewedAt;
    }
}
