package com.healthcare.repository;

import com.healthcare.entity.Appointment;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    boolean existsByDoctorIdAndStartsAtAndStatusNot(Long doctorId, Instant startsAt, Appointment.Status status);
    List<Appointment> findByPatientId(Long patientId);
    List<Appointment> findByDoctorUserId(Long userId);
    @Query("select appointment from Appointment appointment join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId order by appointment.startsAt desc, appointment.id desc")
    List<Appointment> findTimelineForPatient(@Param("patientId") Long patientId, Pageable pageable);
    @Query("select appointment from Appointment appointment join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId and appointment.startsAt >= :now " +
            "and appointment.status in :statuses order by appointment.startsAt, appointment.id")
    List<Appointment> findUpcomingForPatient(@Param("patientId") Long patientId,
                                             @Param("now") Instant now,
                                             @Param("statuses") Collection<Appointment.Status> statuses,
                                             Pageable pageable);
    List<Appointment> findByDoctorIdAndStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNot(
            Long doctorId, Instant start, Instant end, Appointment.Status status);
    List<Appointment> findByStartsAtGreaterThanAndStartsAtLessThanEqualAndStatusIn(
            Instant start, Instant end, Collection<Appointment.Status> statuses);

    @Query("select a.doctor.id from Appointment a where a.id = :id and a.patient.id = :patientId")
    Optional<Long> findDoctorIdForPatient(@Param("id") Long id, @Param("patientId") Long patientId);

    @Query("select a.doctor.id from Appointment a where a.id = :id and a.doctor.user.id = :userId")
    Optional<Long> findDoctorIdForDoctor(@Param("id") Long id, @Param("userId") Long userId);

    @Query("select a from Appointment a where a.doctor.user.id = :userId and a.checkedInAt is not null " +
            "and a.status in :statuses order by a.checkedInAt, a.startsAt, a.id")
    List<Appointment> findWaitingRoom(@Param("userId") Long userId,
                                      @Param("statuses") Collection<Appointment.Status> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);

    @Query("select a from Appointment a where a.doctor.id = :doctorId and a.startsAt >= :start " +
            "and a.startsAt < :end and a.startsAt > :now and a.status in :statuses order by a.id")
    List<Appointment> findConflicts(@Param("doctorId") Long doctorId, @Param("start") Instant start,
                                    @Param("end") Instant end, @Param("now") Instant now,
                                    @Param("statuses") List<Appointment.Status> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.doctor.id = :doctorId and a.startsAt >= :start " +
            "and a.startsAt < :end and a.startsAt > :now and a.status in :statuses order by a.id")
    List<Appointment> findConflictsForUpdate(@Param("doctorId") Long doctorId, @Param("start") Instant start,
                                             @Param("end") Instant end, @Param("now") Instant now,
                                             @Param("statuses") List<Appointment.Status> statuses);

    @Query("select a from Appointment a where a.doctor.id = :doctorId and a.startsAt in :startsAt " +
            "and a.startsAt > :now and a.status in :statuses order by a.id")
    List<Appointment> findConflictsAtSlots(@Param("doctorId") Long doctorId, @Param("startsAt") Collection<Instant> startsAt,
                                           @Param("now") Instant now, @Param("statuses") List<Appointment.Status> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.doctor.id = :doctorId and a.startsAt in :startsAt " +
            "and a.startsAt > :now and a.status in :statuses order by a.id")
    List<Appointment> findConflictsAtSlotsForUpdate(@Param("doctorId") Long doctorId,
                                                    @Param("startsAt") Collection<Instant> startsAt,
                                                    @Param("now") Instant now,
                                                    @Param("statuses") List<Appointment.Status> statuses);
}
