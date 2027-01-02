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

@Entity
@Table(name = "patient_fhir_share_access_events")
public class PatientFhirShareAccessEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "share_id", nullable = false, updatable = false)
    private PatientFhirShare share;

    @Column(name = "accessed_at", nullable = false, updatable = false)
    private Instant accessedAt;

    protected PatientFhirShareAccessEvent() { }

    public PatientFhirShareAccessEvent(PatientFhirShare share, Instant accessedAt) {
        this.share = share;
        this.accessedAt = accessedAt;
    }

    public Long getId() { return id; }
    public PatientFhirShare getShare() { return share; }
    public Instant getAccessedAt() { return accessedAt; }
}
