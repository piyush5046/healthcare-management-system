package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "patient_fhir_shares")
public class PatientFhirShare {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private UserAccount patient;

    @Column(name = "token_hash", nullable = false, updatable = false, unique = true, length = 64)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String tokenHash;

    @Column(nullable = false, updatable = false, length = 255)
    private String categories;

    @Column(name = "recipient_email", nullable = false, updatable = false, length = 254)
    private String recipientEmail;

    @Column(name = "from_date", updatable = false)
    private LocalDate fromDate;

    @Column(name = "through_date", updatable = false)
    private LocalDate throughDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected PatientFhirShare() { }

    public PatientFhirShare(UserAccount patient, String tokenHash, String categories, String recipientEmail,
                            LocalDate fromDate, LocalDate throughDate,
                            Instant createdAt, Instant expiresAt) {
        this.patient = patient;
        this.tokenHash = tokenHash;
        this.categories = categories;
        this.recipientEmail = recipientEmail;
        this.fromDate = fromDate;
        this.throughDate = throughDate;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public String getTokenHash() { return tokenHash; }
    public String getCategories() { return categories; }
    public String getRecipientEmail() { return recipientEmail; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getThroughDate() { return throughDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }

    public void revoke(Instant revokedAt) {
        if (this.revokedAt == null) this.revokedAt = revokedAt;
    }
}
