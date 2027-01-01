package com.healthcare.repository;

import com.healthcare.entity.DoctorReview;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorReviewRepository extends JpaRepository<DoctorReview, Long> {
    Optional<DoctorReview> findByAppointmentId(Long appointmentId);
    boolean existsByAppointmentId(Long appointmentId);
    List<DoctorReview> findTop100ByOrderByCreatedAtDesc();
    List<DoctorReview> findTop100ByAppointment_Doctor_IdAndHiddenFalseOrderByCreatedAtDesc(Long doctorId);
    List<DoctorReview> findTop100ByAppointment_Doctor_User_IdOrderByCreatedAtDesc(Long doctorUserId);

    @Query("select r.appointment.doctor.id as doctorId, avg(r.rating) as averageRating, " +
            "count(r.id) as reviewCount from DoctorReview r where r.hidden = false " +
            "group by r.appointment.doctor.id")
    List<DoctorRatingSummary> summarizeByDoctor();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DoctorReview r where r.id = :id")
    Optional<DoctorReview> findByIdForUpdate(@Param("id") Long id);

    interface DoctorRatingSummary {
        Long getDoctorId();
        Double getAverageRating();
        Long getReviewCount();
    }
}
