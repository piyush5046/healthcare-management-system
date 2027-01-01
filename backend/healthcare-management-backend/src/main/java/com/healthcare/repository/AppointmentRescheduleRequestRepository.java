package com.healthcare.repository;

import com.healthcare.entity.AppointmentRescheduleRequest;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentRescheduleRequestRepository extends JpaRepository<AppointmentRescheduleRequest, Long> {
    List<AppointmentRescheduleRequest> findByAppointmentIdOrderByIdDesc(Long appointmentId);
    Optional<AppointmentRescheduleRequest> findByAppointmentIdAndStatus(Long appointmentId,
                                                                        AppointmentRescheduleRequest.Status status);
    Optional<AppointmentRescheduleRequest> findByIdAndAppointmentId(Long id, Long appointmentId);
}
