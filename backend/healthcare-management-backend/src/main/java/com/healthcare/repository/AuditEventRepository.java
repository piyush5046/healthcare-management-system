package com.healthcare.repository;

import com.healthcare.entity.AuditEvent;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    List<AuditEvent> findTop100ByOrderByIdDesc();
    List<AuditEvent> findByResourceTypeAndResourceIdOrderByIdAsc(String resourceType, Long resourceId);
    List<AuditEvent> findByResourceTypeAndResourceIdInOrderByIdAsc(String resourceType, Collection<Long> resourceIds);
}
