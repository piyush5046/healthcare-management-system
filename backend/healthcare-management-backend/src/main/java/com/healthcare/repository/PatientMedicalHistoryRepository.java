package com.healthcare.repository;

import com.healthcare.entity.PatientMedicalHistory;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientMedicalHistoryRepository extends JpaRepository<PatientMedicalHistory, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select history from PatientMedicalHistory history where history.id = :id")
    Optional<PatientMedicalHistory> findByIdForUpdate(@Param("id") Long id);
}
