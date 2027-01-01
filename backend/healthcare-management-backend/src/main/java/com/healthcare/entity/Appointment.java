package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "appointments", indexes = {
        @Index(name = "idx_appointment_slot", columnList = "doctor_id,starts_at"),
        @Index(name = "idx_appointment_reminder_due", columnList = "status,starts_at"),
        @Index(name = "idx_appointment_waiting_room", columnList = "doctor_id,checked_in_at,status")
})
public class Appointment {
    public enum Status { SCHEDULED, CONFIRMED, IN_PROGRESS, COMPLETED, CANCELLED, NO_SHOW }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private UserAccount patient;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;
    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;
    @Column(name = "checked_in_at")
    private Instant checkedInAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    protected Appointment() { }

    public Appointment(UserAccount patient, Doctor doctor, Instant startsAt) {
        this.patient = patient;
        this.doctor = doctor;
        this.startsAt = startsAt;
        this.status = Status.SCHEDULED;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public Doctor getDoctor() { return doctor; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getCheckedInAt() { return checkedInAt; }
    public Status getStatus() { return status; }
    public void setStartsAt(Instant startsAt) { this.startsAt = startsAt; }
    public void checkIn(Instant checkedInAt) { this.checkedInAt = checkedInAt; }
    public void setStatus(Status status) { this.status = status; }
}
