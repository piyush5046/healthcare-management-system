package com.healthcare.repository;

import com.healthcare.entity.Prescription;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {
    List<Prescription> findByAppointmentId(Long appointmentId);

    @Query("select prescription from Prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.doctor doctor " +
            "where appointment.patient.id = :patientId " +
            "order by appointment.startsAt desc, prescription.id desc")
    List<Prescription> findForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select prescription from Prescription prescription where prescription.id = :id")
    Optional<Prescription> findByIdForUpdate(@Param("id") Long id);
}
