package com.healthcare.repository;

import com.healthcare.entity.PatientFhirShare;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientFhirShareRepository extends JpaRepository<PatientFhirShare, Long> {
    List<PatientFhirShare> findByPatient_IdOrderByCreatedAtDescIdDesc(Long patientId);
    Optional<PatientFhirShare> findByIdAndPatient_Id(Long id, Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT share FROM PatientFhirShare share WHERE share.tokenHash = :tokenHash "
            + "AND share.revokedAt IS NULL AND share.expiresAt > :now")
    Optional<PatientFhirShare> findActiveForUpdate(@Param("tokenHash") String tokenHash,
                                                   @Param("now") Instant now);
}
