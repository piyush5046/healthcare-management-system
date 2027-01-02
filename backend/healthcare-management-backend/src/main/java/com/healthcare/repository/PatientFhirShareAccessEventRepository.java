package com.healthcare.repository;

import com.healthcare.entity.PatientFhirShareAccessEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientFhirShareAccessEventRepository extends JpaRepository<PatientFhirShareAccessEvent, Long> {
    long countByShare_Id(Long shareId);
    List<PatientFhirShareAccessEvent> findTop20ByShare_IdOrderByAccessedAtDesc(Long shareId);
}
