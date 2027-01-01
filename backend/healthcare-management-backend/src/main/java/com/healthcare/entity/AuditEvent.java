package com.healthcare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "audit_events")
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Long actorId;
    @Column(nullable = false, updatable = false, length = 50)
    private String action;
    @Column(nullable = false, updatable = false, length = 30)
    private String resourceType;
    @Column(nullable = false, updatable = false)
    private Long resourceId;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditEvent() { }
    public AuditEvent(Long actorId, String action, String resourceType, Long resourceId) {
        this.actorId = actorId;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.createdAt = Instant.now();
    }
    public Long getId() { return id; }
    public Long getActorId() { return actorId; }
    public String getAction() { return action; }
    public String getResourceType() { return resourceType; }
    public Long getResourceId() { return resourceId; }
    public Instant getCreatedAt() { return createdAt; }
}
