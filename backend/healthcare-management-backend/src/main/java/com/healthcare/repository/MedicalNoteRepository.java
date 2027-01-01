package com.healthcare.repository;

import com.healthcare.entity.MedicalNote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicalNoteRepository extends JpaRepository<MedicalNote, Long> {
    List<MedicalNote> findByAppointmentIdOrderByCreatedAtAsc(Long appointmentId);
}
