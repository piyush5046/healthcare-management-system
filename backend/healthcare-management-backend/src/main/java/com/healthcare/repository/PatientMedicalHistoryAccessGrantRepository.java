package com.healthcare.repository;

import com.healthcare.entity.PatientMedicalHistoryAccessGrant;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientMedicalHistoryAccessGrantRepository
        extends JpaRepository<PatientMedicalHistoryAccessGrant, Long> {
    List<PatientMedicalHistoryAccessGrant> findByPatient_IdOrderByGrantedAtDescIdDesc(Long patientId);
    Optional<PatientMedicalHistoryAccessGrant> findByIdAndPatient_Id(Long id, Long patientId);
    boolean existsByPatient_IdAndDoctor_IdAndRevokedAtIsNullAndExpiresAtAfter(
            Long patientId, Long doctorId, Instant now);
    boolean existsByPatient_IdAndDoctor_User_IdAndRevokedAtIsNullAndExpiresAtAfter(
            Long patientId, Long doctorUserId, Instant now);

    @Query("""
            SELECT accessGrant
            FROM PatientMedicalHistoryAccessGrant accessGrant
            WHERE accessGrant.doctor.user.id = :doctorUserId
              AND accessGrant.revokedAt IS NULL
              AND accessGrant.expiresAt > :now
            ORDER BY accessGrant.expiresAt ASC
            """)
    List<PatientMedicalHistoryAccessGrant> findActiveForDoctor(
            @Param("doctorUserId") Long doctorUserId, @Param("now") Instant now);
}
