package com.healthcare.repository;

import com.healthcare.entity.DoctorAvailability;
import java.time.DayOfWeek;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorAvailabilityRepository extends JpaRepository<DoctorAvailability, Long> {
    List<DoctorAvailability> findByDoctorId(Long doctorId);
    List<DoctorAvailability> findByDoctorIdAndDay(Long doctorId, DayOfWeek day);
    void deleteByDoctorId(Long doctorId);
}
