package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notification_user", columnList = "user_id,id"))
public class Notification {
    public enum Type { APPOINTMENT_BOOKED, APPOINTMENT_STATUS_CHANGED, PRESCRIPTION_ADDED, NOTE_ADDED,
                       INVOICE_ISSUED, INVOICE_MARKED_PAID, APPOINTMENT_TIME_OFF_CONFLICT, APPOINTMENT_RESCHEDULED,
                       RESCHEDULE_REQUESTED, RESCHEDULE_REQUEST_ACCEPTED, RESCHEDULE_REQUEST_DECLINED,
                       RESCHEDULE_REQUEST_WITHDRAWN, APPOINTMENT_REMINDER_24_HOURS, APPOINTMENT_REMINDER_1_HOUR,
                       WAITLIST_SLOT_AVAILABLE, VISIT_SUMMARY_AVAILABLE, VISIT_FOLLOW_UP_REMINDER,
                       LAB_RESULT_AVAILABLE, FOLLOW_UP_TASK_ASSIGNED, FOLLOW_UP_TASK_DUE,
                       FOLLOW_UP_TASK_COMPLETED, FOLLOW_UP_TASK_HELP_REQUESTED, FOLLOW_UP_TASK_REOPENED,
                       PRESCRIPTION_REFILL_REQUESTED, PRESCRIPTION_REFILL_APPROVED, PRESCRIPTION_REFILL_DECLINED,
                       PRE_VISIT_INTAKE_AVAILABLE, LAB_RESULT_FOLLOW_UP_REQUESTED,
                       LAB_RESULT_FOLLOW_UP_RESPONDED, REFERRAL_CREATED, REFERRAL_STATUS_CHANGED,
                       PREVENTIVE_CARE_ADDED, PREVENTIVE_CARE_STATUS_CHANGED,
                       MEDICATION_DOSE_REPORTED, MEDICATION_DOSE_REVIEWED,
                       MED_RECONCILIATION_REPORTED, MED_RECONCILIATION_REVIEWED,
                       ALLERGY_REPORT_SUBMITTED, ALLERGY_REPORT_REVIEWED,
                       REFERRAL_OUTCOME_AVAILABLE, FHIR_SHARE_ACCESSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, updatable = false, length = 32)
    private Type type;
    @Column(nullable = false, updatable = false)
    private Long resourceId;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    private Instant readAt;

    protected Notification() { }
    public Notification(Long userId, Type type, Long resourceId) {
        this.userId = userId;
        this.type = type;
        this.resourceId = resourceId;
        this.createdAt = Instant.now();
    }
    public Long getId() { return id; }
    public Type getType() { return type; }
    public Long getResourceId() { return resourceId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public void markRead() {
        if (readAt == null) {
            readAt = Instant.now();
        }
    }
}
