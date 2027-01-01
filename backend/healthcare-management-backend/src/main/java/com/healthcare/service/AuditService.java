package com.healthcare.service;

import com.healthcare.entity.AuditEvent;
import com.healthcare.repository.AuditEventRepository;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final AuditEventRepository events;

    public AuditService(AuditEventRepository events) {
        this.events = events;
    }

    public void record(Long actorId, String action, String resourceType, Long resourceId) {
        events.save(new AuditEvent(actorId, action, resourceType, resourceId));
    }
}
