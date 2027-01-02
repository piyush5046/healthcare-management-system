package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "lab_orders",
        indexes = @Index(name = "idx_lab_order_appointment_ordered",
                columnList = "appointment_id,ordered_at,id"))
public class LabOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(name = "test_name", nullable = false, length = 200)
    private String testName;
    @Column(length = 1000)
    private String instructions;
    @Column(name = "result_text", columnDefinition = "TEXT")
    private String result;
    @Column(name = "ordered_at", nullable = false, updatable = false)
    private Instant orderedAt;
    @Column(name = "resulted_at")
    private Instant resultedAt;
    @Column(name = "patient_reviewed_at")
    private Instant patientReviewedAt;

    protected LabOrder() { }

    public LabOrder(Appointment appointment, String testName, String instructions) {
        this.appointment = appointment;
        this.testName = testName;
        this.instructions = instructions;
        this.orderedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public String getTestName() { return testName; }
    public String getInstructions() { return instructions; }
    public String getResult() { return result; }
    public Instant getOrderedAt() { return orderedAt; }
    public Instant getResultedAt() { return resultedAt; }
    public Instant getPatientReviewedAt() { return patientReviewedAt; }

    public boolean hasResult() { return result != null; }

    public boolean resultMatches(String candidate) {
        return candidate.equals(result);
    }

    public void publishResult(String result) {
        this.result = result;
        this.resultedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.patientReviewedAt = null;
    }

    public boolean markReviewed() {
        if (patientReviewedAt != null) {
            return false;
        }
        patientReviewedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return true;
    }
}
