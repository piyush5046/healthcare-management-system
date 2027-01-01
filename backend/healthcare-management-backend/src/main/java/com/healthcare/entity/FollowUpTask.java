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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "follow_up_tasks", indexes = {
        @Index(name = "idx_follow_up_task_appointment_due", columnList = "appointment_id,due_date,id"),
        @Index(name = "idx_follow_up_task_due", columnList = "status,due_date,due_reminder_sent_at")
})
public class FollowUpTask {
    public enum Status { OPEN, COMPLETED, NEEDS_HELP }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(nullable = false, length = 200)
    private String title;
    @Column(length = 2000)
    private String description;
    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "due_reminder_sent_at")
    private Instant dueReminderSentAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "completed_at")
    private Instant completedAt;

    protected FollowUpTask() { }

    public FollowUpTask(Appointment appointment, String title, String description, LocalDate dueDate) {
        this.appointment = appointment;
        this.title = title;
        this.description = description;
        this.dueDate = dueDate;
        this.status = Status.OPEN;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public LocalDate getDueDate() { return dueDate; }
    public Status getStatus() { return status; }
    public Instant getDueReminderSentAt() { return dueReminderSentAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }

    public void changeStatus(Status status, Instant changedAt) {
        this.status = status;
        this.completedAt = status == Status.COMPLETED ? changedAt : null;
        this.updatedAt = changedAt;
    }

    public void markDueReminderSent(Instant sentAt) {
        this.dueReminderSentAt = sentAt;
    }
}
