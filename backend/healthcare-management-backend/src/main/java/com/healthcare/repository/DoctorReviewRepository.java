package com.healthcare.repository;

import com.healthcare.entity.DoctorReview;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DoctorReviewRepository extends JpaRepository<DoctorReview, Long> {
    Optional<DoctorReview> findByAppointmentId(Long appointmentId);
    boolean existsByAppointmentId(Long appointmentId);

    @Query("select r.appointment.doctor.id as doctorId, avg(r.rating) as averageRating, " +
            "count(r.id) as reviewCount from DoctorReview r group by r.appointment.doctor.id")
    List<DoctorRatingSummary> summarizeByDoctor();

    interface DoctorRatingSummary {
        Long getDoctorId();
        Double getAverageRating();
        Long getReviewCount();
    }
}
