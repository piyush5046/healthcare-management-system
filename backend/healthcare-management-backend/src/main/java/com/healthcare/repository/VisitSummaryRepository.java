package com.healthcare.repository;

import com.healthcare.entity.VisitSummary;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VisitSummaryRepository extends JpaRepository<VisitSummary, Long> {
    Optional<VisitSummary> findByAppointmentId(Long appointmentId);

    @Query("select summary from VisitSummary summary join fetch summary.appointment appointment " +
            "where appointment.patient.id = :patientId order by summary.updatedAt desc, summary.id desc")
    List<VisitSummary> findRecentForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select summary from VisitSummary summary join fetch summary.appointment appointment " +
            "where appointment.patient.id = :patientId order by summary.updatedAt desc, summary.id desc")
    List<VisitSummary> findTimelineForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select summary.id from VisitSummary summary where summary.followUpDate is not null " +
            "and summary.followUpDate <= :date and summary.followUpReminderSentAt is null " +
            "order by summary.followUpDate, summary.id")
    List<Long> findDueReminderIds(@Param("date") LocalDate date, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select summary from VisitSummary summary where summary.id = :id")
    Optional<VisitSummary> findByIdForUpdate(@Param("id") Long id);
}
