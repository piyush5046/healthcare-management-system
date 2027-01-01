package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "appointment_reminders",
       uniqueConstraints = @UniqueConstraint(name = "uq_appointment_reminder",
               columnNames = {"appointment_id", "appointment_starts_at", "lead_minutes"}))
public class AppointmentReminder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;

    @Column(name = "appointment_starts_at", nullable = false, updatable = false)
    private Instant appointmentStartsAt;

    @Column(name = "lead_minutes", nullable = false, updatable = false)
    private int leadMinutes;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    protected AppointmentReminder() { }

    public AppointmentReminder(Appointment appointment, Instant appointmentStartsAt, int leadMinutes, Instant sentAt) {
        this.appointment = appointment;
        this.appointmentStartsAt = appointmentStartsAt;
        this.leadMinutes = leadMinutes;
        this.sentAt = sentAt;
    }
}
