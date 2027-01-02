package com.healthcare.repository;

import com.healthcare.entity.PatientFhirShare;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientFhirShareRepository extends JpaRepository<PatientFhirShare, Long> {
    List<PatientFhirShare> findByPatient_IdOrderByCreatedAtDescIdDesc(Long patientId);
    Optional<PatientFhirShare> findByIdAndPatient_Id(Long id, Long patientId);
    Optional<PatientFhirShare> findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
            String tokenHash, Instant now);
}
