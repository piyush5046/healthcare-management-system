package com.healthcare.repository;

import com.healthcare.entity.PreVisitIntake;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PreVisitIntakeRepository extends JpaRepository<PreVisitIntake, Long> {
    Optional<PreVisitIntake> findByAppointmentId(Long appointmentId);
}
