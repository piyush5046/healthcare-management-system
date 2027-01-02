package com.healthcare.repository;

import com.healthcare.entity.LabResultFollowUpRequest;
import com.healthcare.entity.LabResultFollowUpRequest.Status;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LabResultFollowUpRequestRepository extends JpaRepository<LabResultFollowUpRequest, Long> {
    boolean existsByLabOrderIdAndStatus(Long labOrderId, Status status);

    List<LabResultFollowUpRequest> findByLabOrderIdInOrderByRequestedAtDescIdDesc(Collection<Long> labOrderIds);

    @Query("select request from LabResultFollowUpRequest request " +
            "join fetch request.labOrder labOrder " +
            "join fetch labOrder.appointment appointment " +
            "join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId and request.status = :status " +
            "order by request.requestedAt asc, request.id asc")
    List<LabResultFollowUpRequest> findPendingForPatient(@Param("patientId") Long patientId,
                                                         @Param("status") Status status,
                                                         Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from LabResultFollowUpRequest request where request.id = :requestId")
    Optional<LabResultFollowUpRequest> findByIdForUpdate(@Param("requestId") Long requestId);

    @Query("select request from LabResultFollowUpRequest request " +
            "join fetch request.labOrder labOrder " +
            "join fetch labOrder.appointment appointment " +
            "where request.status = :status " +
            "and appointment.doctor.user.id = :doctorUserId " +
            "order by request.requestedAt asc, request.id asc")
    List<LabResultFollowUpRequest> findPendingForDoctor(@Param("doctorUserId") Long doctorUserId,
                                                        @Param("status") Status status,
                                                        Pageable pageable);
}
