package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Entity
@Table(name = "visit_summaries",
        uniqueConstraints = @UniqueConstraint(name = "uq_visit_summary_appointment", columnNames = "appointment_id"),
        indexes = @Index(name = "idx_visit_summary_follow_up_due",
                columnList = "follow_up_date,follow_up_reminder_sent_at"))
public class VisitSummary {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(name = "summary_text", nullable = false, columnDefinition = "TEXT")
    private String summary;
    @Column(name = "follow_up_instructions", nullable = false, columnDefinition = "TEXT")
    private String followUpInstructions;
    @Column(name = "follow_up_date")
    private LocalDate followUpDate;
    @Column(name = "follow_up_reminder_sent_at")
    private Instant followUpReminderSentAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected VisitSummary() { }

    public VisitSummary(Appointment appointment, String summary, String followUpInstructions, LocalDate followUpDate) {
        this.appointment = appointment;
        this.summary = summary;
        this.followUpInstructions = followUpInstructions;
        this.followUpDate = followUpDate;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public String getSummary() { return summary; }
    public String getFollowUpInstructions() { return followUpInstructions; }
    public LocalDate getFollowUpDate() { return followUpDate; }
    public Instant getFollowUpReminderSentAt() { return followUpReminderSentAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public boolean matches(String summary, String followUpInstructions, LocalDate followUpDate) {
        return this.summary.equals(summary) && this.followUpInstructions.equals(followUpInstructions)
                && Objects.equals(this.followUpDate, followUpDate);
    }

    public void update(String summary, String followUpInstructions, LocalDate followUpDate) {
        if (!Objects.equals(this.followUpDate, followUpDate)) {
            this.followUpReminderSentAt = null;
        }
        this.summary = summary;
        this.followUpInstructions = followUpInstructions;
        this.followUpDate = followUpDate;
        this.updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public void markFollowUpReminderSent(Instant sentAt) {
        this.followUpReminderSentAt = sentAt;
    }
}
