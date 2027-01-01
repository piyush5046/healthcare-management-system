package com.healthcare.repository;

import com.healthcare.entity.LabOrder;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabOrderRepository extends JpaRepository<LabOrder, Long> {
    List<LabOrder> findByAppointmentIdOrderByOrderedAtDescIdDesc(Long appointmentId);

    Optional<LabOrder> findByIdAndAppointmentId(Long id, Long appointmentId);
}
