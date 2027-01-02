package com.healthcare.repository;

import com.healthcare.entity.MedicationDoseEvent;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationDoseEventRepository extends JpaRepository<MedicationDoseEvent, Long> {
    List<MedicationDoseEvent> findByPrescriptionAppointmentPatientIdOrderByLoggedAtDescIdDesc(
            Long patientId, Pageable pageable);

    @Query("select event from MedicationDoseEvent event " +
            "join fetch event.prescription prescription " +
            "join fetch prescription.appointment appointment " +
            "join fetch appointment.patient " +
            "where appointment.doctor.user.id = :doctorUserId " +
            "order by event.loggedAt desc, event.id desc")
    List<MedicationDoseEvent> findForDoctor(@Param("doctorUserId") Long doctorUserId, Pageable pageable);
}
