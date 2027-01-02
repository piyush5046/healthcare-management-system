package com.healthcare.repository;

import com.healthcare.entity.PreventiveCareItem;
import com.healthcare.entity.PreventiveCareItem.Status;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PreventiveCareItemRepository extends JpaRepository<PreventiveCareItem, Long> {
    List<PreventiveCareItem> findByAppointmentIdOrderByDueDateAscIdAsc(Long appointmentId);

    List<PreventiveCareItem> findByAppointmentPatientIdOrderByDueDateAscIdAsc(Long patientId, Pageable pageable);

    @Query("select item from PreventiveCareItem item join fetch item.appointment appointment " +
            "where appointment.patient.id = :patientId order by item.updatedAt desc, item.id desc")
    List<PreventiveCareItem> findTimelineForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select item from PreventiveCareItem item " +
            "join fetch item.appointment appointment " +
            "join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId and item.status in :statuses " +
            "order by item.dueDate asc, item.id asc")
    List<PreventiveCareItem> findActionableForPatient(@Param("patientId") Long patientId,
                                                      @Param("statuses") List<Status> statuses,
                                                      Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from PreventiveCareItem item where item.id = :id")
    Optional<PreventiveCareItem> findByIdForUpdate(@Param("id") Long id);
}
