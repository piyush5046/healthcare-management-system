package com.healthcare.repository;

import com.healthcare.entity.AuditEvent;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    List<AuditEvent> findByResourceTypeAndResourceIdOrderByIdAsc(String resourceType, Long resourceId);
    List<AuditEvent> findByResourceTypeAndResourceIdInOrderByIdAsc(String resourceType, Collection<Long> resourceIds);

    @Query(value = """
            SELECT auditEvent
            FROM AuditEvent auditEvent
            WHERE (:actorId IS NULL OR auditEvent.actorId = :actorId)
              AND (:action IS NULL OR LOWER(auditEvent.action) LIKE LOWER(CONCAT('%', :action, '%')))
              AND (:resourceType IS NULL OR LOWER(auditEvent.resourceType) LIKE LOWER(CONCAT('%', :resourceType, '%')))
              AND (:resourceId IS NULL OR auditEvent.resourceId = :resourceId)
              AND (:fromTime IS NULL OR auditEvent.createdAt >= :fromTime)
              AND (:throughTime IS NULL OR auditEvent.createdAt <= :throughTime)
            ORDER BY auditEvent.createdAt DESC, auditEvent.id DESC
            """,
            countQuery = """
            SELECT COUNT(auditEvent)
            FROM AuditEvent auditEvent
            WHERE (:actorId IS NULL OR auditEvent.actorId = :actorId)
              AND (:action IS NULL OR LOWER(auditEvent.action) LIKE LOWER(CONCAT('%', :action, '%')))
              AND (:resourceType IS NULL OR LOWER(auditEvent.resourceType) LIKE LOWER(CONCAT('%', :resourceType, '%')))
              AND (:resourceId IS NULL OR auditEvent.resourceId = :resourceId)
              AND (:fromTime IS NULL OR auditEvent.createdAt >= :fromTime)
              AND (:throughTime IS NULL OR auditEvent.createdAt <= :throughTime)
            """)
    Page<AuditEvent> search(@Param("actorId") Long actorId, @Param("action") String action,
                            @Param("resourceType") String resourceType, @Param("resourceId") Long resourceId,
                            @Param("fromTime") Instant fromTime, @Param("throughTime") Instant throughTime,
                            Pageable pageable);
}
