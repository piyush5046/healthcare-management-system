package com.healthcare.controller;

import com.healthcare.entity.AuditEvent;
import com.healthcare.repository.AuditEventRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/audit-events")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private static final int DEFAULT_PAGE_SIZE = 25;
    private static final int MAX_PAGE_SIZE = 100;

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

    public record AuditPageResponse(List<AuditResponse> content, int page, int size,
                                    long totalElements, int totalPages) {
        static AuditPageResponse from(Page<AuditEvent> events) {
            return new AuditPageResponse(events.getContent().stream().map(AuditResponse::from).toList(),
                    events.getNumber(), events.getSize(), events.getTotalElements(), events.getTotalPages());
        }
    }

    @GetMapping
    public AuditPageResponse list(@RequestParam(required = false) Long actorId,
                                  @RequestParam(required = false) String action,
                                  @RequestParam(required = false) String resourceType,
                                  @RequestParam(required = false) Long resourceId,
                                  @RequestParam(required = false)
                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                  @RequestParam(required = false)
                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant through,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE
                || (actorId != null && actorId < 1) || (resourceId != null && resourceId < 1)
                || (from != null && through != null && from.isAfter(through))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid audit search filters");
        }

        Page<AuditEvent> result = events.search(actorId, normalize(action), normalize(resourceType),
                resourceId, from, through, PageRequest.of(page, size));
        return AuditPageResponse.from(result);
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
