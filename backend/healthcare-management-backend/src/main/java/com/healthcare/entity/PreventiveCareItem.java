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

@Entity
@Table(name = "preventive_care_items", indexes = {
        @Index(name = "idx_preventive_care_appointment_due", columnList = "appointment_id,due_date,id"),
        @Index(name = "idx_preventive_care_status_due", columnList = "status,due_date,id")
})
public class PreventiveCareItem {
    public enum Category { SCREENING, VACCINATION, OTHER }
    public enum Status { DUE, SCHEDULED, COMPLETED, DECLINED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, updatable = false)
    private Appointment appointment;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Category category;
    @Column(nullable = false, length = 200)
    private String title;
    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PreventiveCareItem() { }

    public PreventiveCareItem(Appointment appointment, Category category, String title, LocalDate dueDate) {
        this.appointment = appointment;
        this.category = category;
        this.title = title;
        this.dueDate = dueDate;
        this.status = Status.DUE;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = this.createdAt;
    }

    public Long getId() { return id; }
    public Appointment getAppointment() { return appointment; }
    public Category getCategory() { return category; }
    public String getTitle() { return title; }
    public LocalDate getDueDate() { return dueDate; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public boolean canTransitionTo(Status next) {
        return switch (status) {
            case DUE -> next == Status.SCHEDULED || next == Status.COMPLETED || next == Status.DECLINED;
            case SCHEDULED -> next == Status.COMPLETED || next == Status.DECLINED;
            case COMPLETED, DECLINED -> false;
        };
    }

    public void transitionTo(Status next) {
        status = next;
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
