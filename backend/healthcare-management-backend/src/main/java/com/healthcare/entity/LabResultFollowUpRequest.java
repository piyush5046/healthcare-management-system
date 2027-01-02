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

@Entity
@Table(name = "lab_result_follow_up_requests",
        indexes = {
                @Index(name = "idx_lab_result_follow_up_order", columnList = "lab_order_id,requested_at,id"),
                @Index(name = "idx_lab_result_follow_up_status", columnList = "status,requested_at,id")
        })
public class LabResultFollowUpRequest {
    public enum Status { PENDING, RESPONDED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lab_order_id", nullable = false, updatable = false)
    private LabOrder labOrder;
    @Column(name = "patient_message", length = 1000)
    private String patientMessage;
    @Column(name = "doctor_response", length = 2000)
    private String doctorResponse;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;
    @Column(name = "responded_at")
    private Instant respondedAt;

    protected LabResultFollowUpRequest() { }

    public LabResultFollowUpRequest(LabOrder labOrder, String patientMessage) {
        this.labOrder = labOrder;
        this.patientMessage = patientMessage;
        this.status = Status.PENDING;
        this.requestedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() { return id; }
    public LabOrder getLabOrder() { return labOrder; }
    public String getPatientMessage() { return patientMessage; }
    public String getDoctorResponse() { return doctorResponse; }
    public Status getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getRespondedAt() { return respondedAt; }

    public void respond(String response) {
        doctorResponse = response;
        status = Status.RESPONDED;
        respondedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
