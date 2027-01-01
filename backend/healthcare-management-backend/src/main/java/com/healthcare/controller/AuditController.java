package com.healthcare.controller;

import com.healthcare.entity.AuditEvent;
import com.healthcare.repository.AuditEventRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/audit-events")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final AuditEventRepository events;

    public AuditController(AuditEventRepository events) {
        this.events = events;
    }

    public record AuditResponse(Long id, Long actorId, String action, String resourceType,
                                Long resourceId, Instant createdAt) {
        static AuditResponse from(AuditEvent event) {
            return new AuditResponse(event.getId(), event.getActorId(), event.getAction(),
                    event.getResourceType(), event.getResourceId(), event.getCreatedAt());
        }
    }

    @GetMapping
    public List<AuditResponse> list() {
        return events.findTop100ByOrderByIdDesc().stream().map(AuditResponse::from).toList();
    }
}
