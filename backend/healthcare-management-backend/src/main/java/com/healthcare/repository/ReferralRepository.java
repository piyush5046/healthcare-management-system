package com.healthcare.repository;

import com.healthcare.entity.Referral;
import com.healthcare.entity.Referral.Status;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReferralRepository extends JpaRepository<Referral, Long> {
    List<Referral> findByAppointmentIdOrderByCreatedAtDescIdDesc(Long appointmentId);

    List<Referral> findByAppointmentPatientIdOrderByCreatedAtDescIdDesc(Long patientId, Pageable pageable);

    @Query("select referral from Referral referral " +
            "join fetch referral.appointment appointment " +
            "join fetch referral.receivingDoctor " +
            "where appointment.patient.id = :patientId order by referral.updatedAt desc, referral.id desc")
    List<Referral> findTimelineForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select referral from Referral referral " +
            "join fetch referral.appointment appointment " +
            "join fetch appointment.doctor " +
            "join fetch referral.receivingDoctor " +
            "where appointment.patient.id = :patientId and referral.status in :statuses " +
            "order by referral.createdAt asc, referral.id asc")
    List<Referral> findActionableForPatient(@Param("patientId") Long patientId,
                                            @Param("statuses") List<Status> statuses,
                                            Pageable pageable);

    @Query("select referral from Referral referral " +
            "join fetch referral.appointment appointment " +
            "join fetch appointment.patient " +
            "join fetch appointment.doctor " +
            "join fetch referral.receivingDoctor " +
            "where appointment.doctor.user.id = :doctorUserId " +
            "order by referral.createdAt desc, referral.id desc")
    List<Referral> findForReferrerQueue(@Param("doctorUserId") Long doctorUserId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select referral from Referral referral where referral.id = :id")
    Optional<Referral> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select referral from Referral referral " +
            "where referral.specialistAppointment.id = :appointmentId")
    Optional<Referral> findBySpecialistAppointmentIdForUpdate(@Param("appointmentId") Long appointmentId);

    @Query("select referral from Referral referral " +
            "join fetch referral.appointment appointment " +
            "join fetch appointment.doctor " +
            "join fetch referral.receivingDoctor " +
            "where referral.receivingDoctor.user.id = :doctorUserId " +
            "and referral.status in :statuses " +
            "order by referral.createdAt asc, referral.id asc")
    List<Referral> findForDoctorQueue(@Param("doctorUserId") Long doctorUserId,
                                      @Param("statuses") List<Status> statuses,
                                      Pageable pageable);
}
