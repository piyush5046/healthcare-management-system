package com.healthcare.repository;

import com.healthcare.entity.AppointmentReschedule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentRescheduleRepository extends JpaRepository<AppointmentReschedule, Long> {
    List<AppointmentReschedule> findByAppointmentIdOrderByIdDesc(Long appointmentId);
    List<AppointmentReschedule> findByAppointmentIdOrderByIdAsc(Long appointmentId);
}
