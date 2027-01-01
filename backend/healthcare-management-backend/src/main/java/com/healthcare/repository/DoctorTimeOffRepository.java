package com.healthcare.repository;

import com.healthcare.entity.DoctorTimeOff;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorTimeOffRepository extends JpaRepository<DoctorTimeOff, Long> {
    List<DoctorTimeOff> findByDoctorIdOrderByDateAscStartMinuteAscIdAsc(Long doctorId);
    List<DoctorTimeOff> findByDoctorIdAndDate(Long doctorId, LocalDate date);
    Optional<DoctorTimeOff> findByIdAndDoctorId(Long id, Long doctorId);
    boolean existsByDoctorIdAndDateAndStartMinuteLessThanAndEndMinuteGreaterThan(
            Long doctorId, LocalDate date, int endMinute, int startMinute);
}
