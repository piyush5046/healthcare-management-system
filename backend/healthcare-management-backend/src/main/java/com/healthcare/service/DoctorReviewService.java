package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.DoctorReview;
import com.healthcare.entity.Doctor;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.DoctorReviewRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DoctorReviewService {
    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final DoctorReviewRepository reviews;
    private final AuditService audit;

    public DoctorReviewService(AppointmentRepository appointments, DoctorRepository doctors,
                               DoctorReviewRepository reviews, AuditService audit) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.reviews = reviews;
        this.audit = audit;
    }

    public record ReviewResponse(Long id, int rating, String comment, Instant createdAt,
                                 String doctorResponse, Instant doctorResponseAt) {
        static ReviewResponse from(DoctorReview review) {
            return new ReviewResponse(review.getId(), review.getRating(), review.getComment(), review.getCreatedAt(),
                    review.getDoctorResponse(), review.getDoctorResponseAt());
        }
    }
    public record DoctorReviewResponse(Long id, int rating, String comment, Instant createdAt,
                                       String doctorResponse, Instant doctorResponseAt, boolean hidden) {
        static DoctorReviewResponse from(DoctorReview review) {
            return new DoctorReviewResponse(review.getId(), review.getRating(), review.getComment(),
                    review.getCreatedAt(), review.getDoctorResponse(), review.getDoctorResponseAt(),
                    review.isHidden());
        }
    }
    public record ModerationResponse(Long id, Long appointmentId, String doctorName, int rating,
                                     String comment, Instant createdAt, boolean hidden) {
        static ModerationResponse from(DoctorReview review) {
            return new ModerationResponse(review.getId(), review.getAppointment().getId(),
                    review.getAppointment().getDoctor().getName(), review.getRating(), review.getComment(),
                    review.getCreatedAt(), review.isHidden());
        }
    }

    @Transactional(readOnly = true)
    public List<ModerationResponse> listForModeration() {
        return reviews.findTop100ByOrderByCreatedAtDesc().stream().map(ModerationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> listPublicForDoctor(Long doctorId) {
        if (!doctors.existsById(doctorId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return reviews.findTop100ByAppointment_Doctor_IdAndHiddenFalseOrderByCreatedAtDesc(doctorId)
                .stream().map(ReviewResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<DoctorReviewResponse> listForDoctor(Long doctorUserId) {
        Doctor doctor = doctors.findByUserId(doctorUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return reviews.findTop100ByAppointment_Doctor_User_IdOrderByCreatedAtDesc(doctor.getUser().getId())
                .stream().map(DoctorReviewResponse::from).toList();
    }

    @Transactional
    public DoctorReviewResponse respond(Long reviewId, String response, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        DoctorReview review = ownedReview(reviewId, doctorUserId);
        if (review.isHidden()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hidden reviews cannot be answered");
        }
        String normalized = response.trim();
        String current = review.getDoctorResponse();
        if (!normalized.equals(current)) {
            review.setDoctorResponse(normalized);
            audit.record(doctorUserId, current == null ? "DOCTOR_REVIEW_RESPONSE_ADDED"
                    : "DOCTOR_REVIEW_RESPONSE_UPDATED", "DOCTOR_REVIEW", reviewId);
        }
        return DoctorReviewResponse.from(review);
    }

    @Transactional
    public void removeResponse(Long reviewId, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        DoctorReview review = ownedReview(reviewId, doctorUserId);
        if (review.getDoctorResponse() != null) {
            review.setDoctorResponse(null);
            audit.record(doctorUserId, "DOCTOR_REVIEW_RESPONSE_REMOVED", "DOCTOR_REVIEW", reviewId);
        }
    }

    @Transactional
    public ModerationResponse setHidden(Long reviewId, boolean hidden, Authentication auth) {
        DoctorReview review = reviews.findByIdForUpdate(reviewId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (review.isHidden() != hidden) {
            review.setHidden(hidden);
            audit.record((Long) auth.getPrincipal(),
                    hidden ? "DOCTOR_REVIEW_HIDDEN" : "DOCTOR_REVIEW_RESTORED", "DOCTOR_REVIEW", reviewId);
        }
        return ModerationResponse.from(review);
    }

    @Transactional(readOnly = true)
    public Optional<ReviewResponse> ownReview(Long appointmentId, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        Appointment appointment = appointments.findById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointment.getPatient().getId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return reviews.findByAppointmentId(appointmentId).map(ReviewResponse::from);
    }

    @Transactional
    public ReviewResponse submit(Long appointmentId, int rating, String comment, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        Appointment appointment = appointments.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointment.getPatient().getId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (appointment.getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only completed appointments can be reviewed");
        }
        if (reviews.existsByAppointmentId(appointmentId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A review has already been submitted for this appointment");
        }
        String normalizedComment = comment == null ? null : comment.trim();
        DoctorReview review = reviews.save(new DoctorReview(appointment, rating,
                normalizedComment == null || normalizedComment.isEmpty() ? null : normalizedComment));
        audit.record(patientId, "DOCTOR_REVIEW_SUBMITTED", "DOCTOR_REVIEW", review.getId());
        return ReviewResponse.from(review);
    }

    private DoctorReview ownedReview(Long reviewId, Long doctorUserId) {
        DoctorReview review = reviews.findByIdForUpdate(reviewId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!review.getAppointment().getDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return review;
    }
}
