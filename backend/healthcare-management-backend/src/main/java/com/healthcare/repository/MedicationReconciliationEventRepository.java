package com.healthcare.repository;

import com.healthcare.entity.MedicationReconciliationEvent;
import com.healthcare.entity.MedicationReconciliationEvent.ClinicianDecision;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationReconciliationEventRepository
        extends JpaRepository<MedicationReconciliationEvent, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from MedicationReconciliationEvent event where event.id = :id")
    Optional<MedicationReconciliationEvent> findByIdForUpdate(@Param("id") Long id);

    boolean existsByPrescription_IdAndReviewedAtIsNull(Long prescriptionId);

    List<MedicationReconciliationEvent> findByPrescriptionAppointmentPatientIdOrderByReportedAtDescIdDesc(
            Long patientId, Pageable pageable);

    @Query("select event from MedicationReconciliationEvent event " +
            "join fetch event.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "where appointment.patient.id = :patientId order by event.reportedAt desc, event.id desc")
    List<MedicationReconciliationEvent> findTimelineForPatient(
            @Param("patientId") Long patientId, Pageable pageable);

    @Query("select event from MedicationReconciliationEvent event " +
            "join fetch event.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId " +
            "and (event.reviewedAt is null or event.clinicianDecision = :followUpRequired) " +
            "and not exists (select newer.id from MedicationReconciliationEvent newer " +
            "where newer.prescription.id = prescription.id " +
            "and (newer.reportedAt > event.reportedAt " +
            "or (newer.reportedAt = event.reportedAt and newer.id > event.id))) " +
            "order by event.reportedAt asc, event.id asc")
    List<MedicationReconciliationEvent> findActionableForPatient(
            @Param("patientId") Long patientId,
            @Param("followUpRequired") ClinicianDecision followUpRequired,
            Pageable pageable);

    @Query("select event from MedicationReconciliationEvent event " +
            "join fetch event.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.patient " +
            "where appointment.doctor.user.id = :doctorUserId and event.reviewedAt is null " +
            "order by event.reportedAt asc, event.id asc")
    List<MedicationReconciliationEvent> findPendingReviewForDoctor(
            @Param("doctorUserId") Long doctorUserId, Pageable pageable);

    @Query("select event from MedicationReconciliationEvent event " +
            "join fetch event.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.patient " +
            "where appointment.doctor.user.id = :doctorUserId " +
            "order by event.reportedAt desc, event.id desc")
    List<MedicationReconciliationEvent> findForDoctor(@Param("doctorUserId") Long doctorUserId, Pageable pageable);
}
