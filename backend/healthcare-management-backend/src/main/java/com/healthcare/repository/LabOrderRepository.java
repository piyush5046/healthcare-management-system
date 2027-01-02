package com.healthcare.repository;

import com.healthcare.entity.LabOrder;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LabOrderRepository extends JpaRepository<LabOrder, Long> {
    List<LabOrder> findByAppointmentIdOrderByOrderedAtDescIdDesc(Long appointmentId);

    Optional<LabOrder> findByIdAndAppointmentId(Long id, Long appointmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select labOrder from LabOrder labOrder where labOrder.id = :id and labOrder.appointment.id = :appointmentId")
    Optional<LabOrder> findByIdAndAppointmentIdForUpdate(@Param("id") Long id,
                                                         @Param("appointmentId") Long appointmentId);

    @Query("select labOrder from LabOrder labOrder join fetch labOrder.appointment appointment " +
            "where appointment.patient.id = :patientId and labOrder.result is not null " +
            "order by labOrder.resultedAt desc, labOrder.id desc")
    List<LabOrder> findRecentResultsForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select labOrder from LabOrder labOrder join fetch labOrder.appointment appointment " +
            "where appointment.patient.id = :patientId and labOrder.result is not null " +
            "order by labOrder.resultedAt desc, labOrder.id desc")
    List<LabOrder> findTimelineResultsForPatient(@Param("patientId") Long patientId, Pageable pageable);
}
