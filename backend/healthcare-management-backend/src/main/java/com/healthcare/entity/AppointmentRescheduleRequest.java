package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "appointment_reschedule_requests",
       indexes = @Index(name = "idx_reschedule_request_appointment", columnList = "appointment_id,id"))
public class AppointmentRescheduleRequest {
    public enum Status { PENDING, ACCEPTED, DECLINED, WITHDRAWN, CLOSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(nullable = false, updatable = false)
    private Instant proposedStartsAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(nullable = false, updatable = false)
    private Instant requestedAt;
    private Instant resolvedAt;

    protected AppointmentRescheduleRequest() { }

    public AppointmentRescheduleRequest(Appointment appointment, Instant proposedStartsAt) {
        this.appointment = appointment;
        this.proposedStartsAt = proposedStartsAt;
        this.status = Status.PENDING;
        this.requestedAt = Instant.now();
    }

    public void resolve(Status status) {
        if (this.status != Status.PENDING || status == Status.PENDING) {
            throw new IllegalStateException("Invalid reschedule request transition");
        }
        this.status = status;
        this.resolvedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public Instant getProposedStartsAt() { return proposedStartsAt; }
    public Status getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getResolvedAt() { return resolvedAt; }
}
