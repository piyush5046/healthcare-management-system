package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "doctor_invitations")
public class DoctorInvitation {
    public enum DeliveryStatus { QUEUED, SENT, FAILED, UNKNOWN }

    @Id
    @Column(name = "doctor_id")
    private Long doctorId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "doctor_id")
    private Doctor doctor;

    @Column(name = "token_hash", unique = true, length = 64)
    private String tokenHash;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "delivery_status", nullable = false, length = 16)
    private DeliveryStatus deliveryStatus;

    protected DoctorInvitation() { }

    public DoctorInvitation(Doctor doctor, String tokenHash, Instant sentAt, Instant expiresAt) {
        this.doctor = doctor;
        resend(tokenHash, sentAt, expiresAt);
    }

    public void resend(String tokenHash, Instant sentAt, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.sentAt = sentAt;
        this.expiresAt = expiresAt;
        this.revokedAt = null;
        this.deliveryStatus = DeliveryStatus.QUEUED;
    }

    public void revoke(Instant now) {
        this.tokenHash = null;
        this.revokedAt = now;
        if (deliveryStatus == DeliveryStatus.QUEUED) deliveryStatus = DeliveryStatus.UNKNOWN;
    }

    public Doctor getDoctor() { return doctor; }
    public String getTokenHash() { return tokenHash; }
    public Instant getSentAt() { return sentAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public DeliveryStatus getDeliveryStatus() { return deliveryStatus; }
}
