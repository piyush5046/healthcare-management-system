package com.healthcare.repository;

import com.healthcare.entity.AllergyReconciliationEvent;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AllergyReconciliationEventRepository extends JpaRepository<AllergyReconciliationEvent, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from AllergyReconciliationEvent event where event.id = :id")
    Optional<AllergyReconciliationEvent> findByIdForUpdate(@Param("id") Long id);

    List<AllergyReconciliationEvent> findByPatient_IdOrderByReportedAtDescIdDesc(Long patientId, Pageable pageable);

    List<AllergyReconciliationEvent> findByDoctor_User_IdAndPatient_IdOrderByReportedAtDescIdDesc(
            Long doctorUserId, Long patientId, Pageable pageable);
}
