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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "referrals", indexes = {
        @Index(name = "idx_referral_appointment_created", columnList = "appointment_id,created_at,id"),
        @Index(name = "idx_referral_doctor_status_created", columnList = "receiving_doctor_id,status,created_at,id")
})
public class Referral {
    public enum Status { REQUESTED, ACCEPTED, DECLINED, SCHEDULED, COMPLETED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receiving_doctor_id", nullable = false, updatable = false)
    private Doctor receivingDoctor;
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "specialist_appointment_id", unique = true)
    private Appointment specialistAppointment;
    @Column(nullable = false, length = 1000)
    private String reason;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "scheduled_at")
    private Instant scheduledAt;
    @Column(name = "completed_at")
    private Instant completedAt;
    @Column(name = "outcome_summary", length = 2000)
    private String outcomeSummary;

    protected Referral() { }

    public Referral(Appointment appointment, Doctor receivingDoctor, String reason) {
        this.appointment = appointment;
        this.receivingDoctor = receivingDoctor;
        this.reason = reason;
        this.status = Status.REQUESTED;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public Doctor getReceivingDoctor() { return receivingDoctor; }
    public Appointment getSpecialistAppointment() { return specialistAppointment; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getScheduledAt() { return scheduledAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getOutcomeSummary() { return outcomeSummary; }

    public boolean canTransitionTo(Status next) {
        return switch (status) {
            case REQUESTED -> next == Status.ACCEPTED || next == Status.DECLINED;
            case ACCEPTED -> next == Status.SCHEDULED;
            case SCHEDULED -> next == Status.COMPLETED;
            case DECLINED, COMPLETED -> false;
        };
    }

    public void transitionTo(Status next, Instant scheduledAt, String outcomeSummary, Instant transitionedAt) {
        status = next;
        if (next == Status.SCHEDULED) this.scheduledAt = scheduledAt;
        if (next == Status.COMPLETED) {
            this.completedAt = transitionedAt;
            this.outcomeSummary = outcomeSummary;
        }
        updatedAt = transitionedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public void scheduleSpecialistVisit(Appointment appointment, Instant scheduledAt, Instant transitionedAt) {
        status = Status.SCHEDULED;
        specialistAppointment = appointment;
        this.scheduledAt = scheduledAt;
        updatedAt = transitionedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public void rescheduleSpecialistVisit(Instant scheduledAt, Instant transitionedAt) {
        this.scheduledAt = scheduledAt;
        updatedAt = transitionedAt.truncatedTo(ChronoUnit.MICROS);
    }

    public void releaseSpecialistVisit(Instant transitionedAt) {
        status = Status.ACCEPTED;
        specialistAppointment = null;
        scheduledAt = null;
        updatedAt = transitionedAt.truncatedTo(ChronoUnit.MICROS);
    }
}
