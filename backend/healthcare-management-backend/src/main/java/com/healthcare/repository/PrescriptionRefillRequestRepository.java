package com.healthcare.repository;

import com.healthcare.entity.PrescriptionRefillRequest;
import com.healthcare.entity.PrescriptionRefillRequest.Status;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrescriptionRefillRequestRepository extends JpaRepository<PrescriptionRefillRequest, Long> {
    boolean existsByPrescriptionIdAndStatus(Long prescriptionId, Status status);

    @Query("select request from PrescriptionRefillRequest request " +
            "join fetch request.prescription prescription where prescription.id in :prescriptionIds " +
            "order by request.requestedAt desc, request.id desc")
    List<PrescriptionRefillRequest> findForPrescriptions(@Param("prescriptionIds") List<Long> prescriptionIds);

    @Query("select request from PrescriptionRefillRequest request " +
            "join fetch request.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.patient patient " +
            "join fetch appointment.doctor doctor " +
            "where doctor.user.id = :doctorUserId and request.status = :status " +
            "order by request.requestedAt, request.id")
    List<PrescriptionRefillRequest> findForDoctor(@Param("doctorUserId") Long doctorUserId,
                                                   @Param("status") Status status,
                                                   Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from PrescriptionRefillRequest request where request.id = :id")
    Optional<PrescriptionRefillRequest> findByIdForUpdate(@Param("id") Long id);
}
