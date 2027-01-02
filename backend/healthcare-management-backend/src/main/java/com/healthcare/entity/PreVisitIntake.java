package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Entity
@Table(name = "pre_visit_intakes",
        uniqueConstraints = @UniqueConstraint(name = "uq_pre_visit_intake_appointment",
                columnNames = "appointment_id"))
public class PreVisitIntake {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Column(name = "visit_reason", nullable = false, length = 1000)
    private String visitReason;
    @Column(name = "recent_updates", length = 3000)
    private String recentUpdates;
    @Column(name = "accessibility_needs", length = 1000)
    private String accessibilityNeeds;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PreVisitIntake() { }

    public PreVisitIntake(Appointment appointment, String visitReason, String recentUpdates,
                          String accessibilityNeeds) {
        this.appointment = appointment;
        this.visitReason = visitReason;
        this.recentUpdates = recentUpdates;
        this.accessibilityNeeds = accessibilityNeeds;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public String getVisitReason() { return visitReason; }
    public String getRecentUpdates() { return recentUpdates; }
    public String getAccessibilityNeeds() { return accessibilityNeeds; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public boolean matches(String visitReason, String recentUpdates, String accessibilityNeeds) {
        return this.visitReason.equals(visitReason)
                && Objects.equals(this.recentUpdates, recentUpdates)
                && Objects.equals(this.accessibilityNeeds, accessibilityNeeds);
    }

    public void update(String visitReason, String recentUpdates, String accessibilityNeeds) {
        this.visitReason = visitReason;
        this.recentUpdates = recentUpdates;
        this.accessibilityNeeds = accessibilityNeeds;
        this.updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
