package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "appointment_reschedules",
       indexes = @Index(name = "idx_reschedule_appointment", columnList = "appointment_id,id"))
public class AppointmentReschedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(nullable = false, updatable = false)
    private Long actorId;
    @Column(nullable = false, updatable = false, length = 20)
    private String actorRole;
    @Column(nullable = false, updatable = false)
    private Instant previousStartsAt;
    @Column(nullable = false, updatable = false)
    private Instant newStartsAt;
    @Column(nullable = false, updatable = false)
    private Instant changedAt;

    protected AppointmentReschedule() { }

    public AppointmentReschedule(Appointment appointment, Long actorId, String actorRole,
                                 Instant previousStartsAt, Instant newStartsAt) {
        this.appointment = appointment;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.previousStartsAt = previousStartsAt;
        this.newStartsAt = newStartsAt;
        this.changedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getActorId() { return actorId; }
    public String getActorRole() { return actorRole; }
    public Instant getPreviousStartsAt() { return previousStartsAt; }
    public Instant getNewStartsAt() { return newStartsAt; }
    public Instant getChangedAt() { return changedAt; }
}
