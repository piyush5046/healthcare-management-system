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

    @Column(name = "encrypted_token", length = 256)
    private String encryptedToken;

    @Column(name = "delivery_attempts", nullable = false)
    private int deliveryAttempts;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "delivery_lease_id", length = 36)
    private String deliveryLeaseId;

    @Column(name = "delivery_lease_until")
    private Instant deliveryLeaseUntil;

    @Column(name = "delivery_error", length = 24)
    private String deliveryError;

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
        this.encryptedToken = null;
        this.deliveryAttempts = 0;
        this.lastAttemptAt = null;
        this.nextAttemptAt = sentAt;
        this.deliveryLeaseId = null;
        this.deliveryLeaseUntil = null;
        this.deliveryError = null;
    }

    public void revoke(Instant now) {
        this.tokenHash = null;
        this.revokedAt = now;
        if (deliveryStatus == DeliveryStatus.QUEUED) deliveryStatus = DeliveryStatus.UNKNOWN;
        clearDeliveryPayload();
    }

    public void queueEncryptedToken(String encryptedToken) { this.encryptedToken = encryptedToken; }

    public void claimDelivery(String leaseId, Instant now, Instant leaseUntil) {
        this.deliveryLeaseId = leaseId;
        this.deliveryLeaseUntil = leaseUntil;
        this.lastAttemptAt = now;
        this.deliveryError = null;
        this.deliveryAttempts++;
    }

    public void retryDelivery(Instant nextAttemptAt) {
        this.deliveryError = "SMTP_ERROR";
        this.nextAttemptAt = nextAttemptAt;
        this.deliveryLeaseId = null;
        this.deliveryLeaseUntil = null;
    }

    public void finishDelivery(DeliveryStatus status, String error) {
        this.deliveryStatus = status;
        this.deliveryError = error;
        clearDeliveryPayload();
    }

    private void clearDeliveryPayload() {
        this.encryptedToken = null;
        this.nextAttemptAt = null;
        this.deliveryLeaseId = null;
        this.deliveryLeaseUntil = null;
    }

    public Doctor getDoctor() { return doctor; }
    public String getTokenHash() { return tokenHash; }
    public Instant getSentAt() { return sentAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public DeliveryStatus getDeliveryStatus() { return deliveryStatus; }
    public String getEncryptedToken() { return encryptedToken; }
    public int getDeliveryAttempts() { return deliveryAttempts; }
    public Instant getLastAttemptAt() { return lastAttemptAt; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getDeliveryLeaseId() { return deliveryLeaseId; }
    public Instant getDeliveryLeaseUntil() { return deliveryLeaseUntil; }
    public String getDeliveryError() { return deliveryError; }
}
