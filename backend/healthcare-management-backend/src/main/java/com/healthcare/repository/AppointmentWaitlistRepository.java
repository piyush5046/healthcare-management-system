package com.healthcare.repository;

import com.healthcare.entity.AppointmentWaitlistEntry;
import com.healthcare.entity.AppointmentWaitlistEntry.Status;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentWaitlistRepository extends JpaRepository<AppointmentWaitlistEntry, Long> {
    List<AppointmentWaitlistEntry> findByPatientIdOrderByCreatedAtDesc(Long patientId);
    Optional<AppointmentWaitlistEntry> findByPatientIdAndDoctorIdAndStartsAt(Long patientId, Long doctorId, Instant startsAt);
    boolean existsByDoctorIdAndStartsAtAndStatus(Long doctorId, Instant startsAt, Status status);
    boolean existsByDoctorIdAndStartsAtAndStatusAndOfferExpiresAtAfter(
            Long doctorId, Instant startsAt, Status status, Instant now);
    List<AppointmentWaitlistEntry> findByDoctorIdAndOfferExpiresAtAfterAndStatus(
            Long doctorId, Instant now, Status status);

    @Query("select e.doctor.id from AppointmentWaitlistEntry e where e.id = :id")
    Optional<Long> findDoctorIdById(@Param("id") Long id);

    @Query("select e.id from AppointmentWaitlistEntry e " +
            "where e.status = :status and e.offerExpiresAt <= :now")
    List<Long> findExpiredOfferIds(@Param("status") Status status, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AppointmentWaitlistEntry> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AppointmentWaitlistEntry> findByIdAndPatientId(Long id, Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AppointmentWaitlistEntry> findByDoctorIdAndStartsAtAndStatusOrderByCreatedAtAscIdAsc(
            Long doctorId, Instant startsAt, Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AppointmentWaitlistEntry> findByDoctorIdAndStartsAtAndStatusInOrderByCreatedAtAscIdAsc(
            Long doctorId, Instant startsAt, Collection<Status> statuses);
}
