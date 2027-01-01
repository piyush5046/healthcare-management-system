package com.healthcare.repository;

import com.healthcare.entity.AppointmentWaitlistEntry;
import com.healthcare.entity.AppointmentWaitlistEntry.Status;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface AppointmentWaitlistRepository extends JpaRepository<AppointmentWaitlistEntry, Long> {
    List<AppointmentWaitlistEntry> findByPatientIdOrderByCreatedAtDesc(Long patientId);
    Optional<AppointmentWaitlistEntry> findByPatientIdAndDoctorIdAndStartsAt(Long patientId, Long doctorId, Instant startsAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AppointmentWaitlistEntry> findByIdAndPatientId(Long id, Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AppointmentWaitlistEntry> findByDoctorIdAndStartsAtAndStatusOrderById(
            Long doctorId, Instant startsAt, Status status);
}
