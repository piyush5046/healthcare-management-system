package com.healthcare.repository;

import com.healthcare.entity.PatientMedicalHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientMedicalHistoryRepository extends JpaRepository<PatientMedicalHistory, Long> { }
