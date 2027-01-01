package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "appointment_waitlist",
       uniqueConstraints = @UniqueConstraint(name = "uq_waitlist_patient_slot",
               columnNames = {"patient_id", "doctor_id", "starts_at"}),
       indexes = @Index(name = "idx_waitlist_slot_status", columnList = "doctor_id,starts_at,status"))
public class AppointmentWaitlistEntry {
    public enum Status { WAITING, NOTIFIED, OFFERED, BOOKED, EXPIRED, CLOSED, WITHDRAWN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private UserAccount patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false, updatable = false)
    private Doctor doctor;

    @Column(name = "starts_at", nullable = false, updatable = false)
    private Instant startsAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "notified_at")
    private Instant notifiedAt;

    @Column(name = "offer_expires_at")
    private Instant offerExpiresAt;

    protected AppointmentWaitlistEntry() { }

    public AppointmentWaitlistEntry(UserAccount patient, Doctor doctor, Instant startsAt) {
        this.patient = patient;
        this.doctor = doctor;
        this.startsAt = startsAt;
        this.status = Status.WAITING;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public Doctor getDoctor() { return doctor; }
    public Instant getStartsAt() { return startsAt; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getNotifiedAt() { return notifiedAt; }
    public Instant getOfferExpiresAt() { return offerExpiresAt; }

    public void rejoin() {
        status = Status.WAITING;
        createdAt = Instant.now();
        notifiedAt = null;
        offerExpiresAt = null;
    }

    public void offerSlot(Instant now, Instant expiresAt) {
        status = Status.OFFERED;
        notifiedAt = now;
        offerExpiresAt = expiresAt;
    }

    public void markBooked() {
        status = Status.BOOKED;
        offerExpiresAt = null;
    }

    public void expireOffer() {
        status = Status.EXPIRED;
        offerExpiresAt = null;
    }

    public void close() {
        status = Status.CLOSED;
        offerExpiresAt = null;
    }

    public void withdraw() {
        status = Status.WITHDRAWN;
        offerExpiresAt = null;
    }
}
