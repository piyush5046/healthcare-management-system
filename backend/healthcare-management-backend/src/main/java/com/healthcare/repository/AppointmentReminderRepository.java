package com.healthcare.repository;

import com.healthcare.entity.AppointmentReminder;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentReminderRepository extends JpaRepository<AppointmentReminder, Long> {
    boolean existsByAppointmentIdAndAppointmentStartsAtAndLeadMinutes(
            Long appointmentId, Instant appointmentStartsAt, int leadMinutes);
}
