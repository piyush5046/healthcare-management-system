package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Referral;
import com.healthcare.entity.Referral.Status;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.ReferralRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReferralService {
    private static final int PATIENT_REFERRAL_LIMIT = 100;
    private static final int DOCTOR_QUEUE_LIMIT = 100;
    private static final List<Status> ACTIVE_STATUSES =
            List.of(Status.REQUESTED, Status.ACCEPTED, Status.SCHEDULED);

    public record ReferralResponse(Long id, Long sourceAppointmentId, Long patientId,
                                   Long referringDoctorId, String referringDoctorName,
                                   Long receivingDoctorId, String receivingDoctorName,
                                   String receivingSpecialization, String reason, Status status,
                                   Instant createdAt, Instant updatedAt, Long specialistAppointmentId,
                                   Instant scheduledAt,
                                   Instant completedAt, String outcomeSummary) {
        static ReferralResponse from(Referral referral) {
            Appointment appointment = referral.getAppointment();
            Doctor referringDoctor = appointment.getDoctor();
            Doctor receivingDoctor = referral.getReceivingDoctor();
            return new ReferralResponse(referral.getId(), appointment.getId(),
                    appointment.getPatient().getId(), referringDoctor.getId(), referringDoctor.getName(),
                    receivingDoctor.getId(), receivingDoctor.getName(), receivingDoctor.getSpecialization(),
                    referral.getReason(), referral.getStatus(), referral.getCreatedAt(), referral.getUpdatedAt(),
                    referral.getSpecialistAppointment() == null ? null : referral.getSpecialistAppointment().getId(),
                    referral.getScheduledAt(), referral.getCompletedAt(), referral.getOutcomeSummary());
        }
    }

    private final AppointmentAccess access;
    private final DoctorRepository doctors;
    private final ReferralRepository referrals;
    private final AuditService audit;
    private final NotificationService notifications;

    public ReferralService(AppointmentAccess access, DoctorRepository doctors, ReferralRepository referrals,
                           AuditService audit, NotificationService notifications) {
        this.access = access;
        this.doctors = doctors;
        this.referrals = referrals;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<ReferralResponse> forAppointment(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "REFERRALS_READ", "APPOINTMENT", appointmentId);
        return referrals.findByAppointmentIdOrderByCreatedAtDescIdDesc(appointmentId).stream()
                .map(ReferralResponse::from).toList();
    }

    @Transactional
    public List<ReferralResponse> patientReferrals(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        List<Referral> records = referrals.findByAppointmentPatientIdOrderByCreatedAtDescIdDesc(
                patientId, PageRequest.of(0, PATIENT_REFERRAL_LIMIT));
        records.forEach(referral -> audit.record(patientId, "PATIENT_REFERRAL_READ", "REFERRAL", referral.getId()));
        return records.stream().map(ReferralResponse::from).toList();
    }

    @Transactional
    public List<ReferralResponse> doctorQueue(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        List<Referral> records = referrals.findForDoctorQueue(
                doctorUserId, ACTIVE_STATUSES, PageRequest.of(0, DOCTOR_QUEUE_LIMIT));
        records.forEach(referral -> audit.record(doctorUserId, "DOCTOR_REFERRAL_QUEUE_READ",
                "REFERRAL", referral.getId()));
        return records.stream().map(ReferralResponse::from).toList();
    }

    @Transactional
    public List<ReferralResponse> doctorOutbox(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        List<Referral> records = referrals.findForReferrerQueue(
        doctorUserId, PageRequest.of(0, DOCTOR_QUEUE_LIMIT));
        records.forEach(referral -> audit.record(doctorUserId, "DOCTOR_REFERRAL_OUTBOX_READ",
        "REFERRAL", referral.getId()));
        return records.stream().map(ReferralResponse::from).toList();
    }

    @Transactional
    public ReferralResponse create(Long appointmentId, Long receivingDoctorId, String reason,
                                   Authentication auth) {
        Appointment appointment = access.forDoctorWrite(appointmentId, auth);
        Doctor receivingDoctor = doctors.findByIdAndUser_AccountActiveTrue(receivingDoctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (receivingDoctor.getId().equals(appointment.getDoctor().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Choose a different specialist");
        }
        Referral referral = referrals.save(new Referral(appointment, receivingDoctor, reason.trim()));
        audit.record((Long) auth.getPrincipal(), "REFERRAL_CREATED", "REFERRAL", referral.getId());
        notifications.send(appointment.getPatient().getId(), Notification.Type.REFERRAL_CREATED, referral.getId());
        notifications.send(receivingDoctor.getUser().getId(), Notification.Type.REFERRAL_CREATED, referral.getId());
        return ReferralResponse.from(referral);
    }

    @Transactional
    public ReferralResponse transition(Long referralId, Status nextStatus, Instant scheduledAt,
                                       String outcomeSummary, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        Referral referral = referrals.findByIdForUpdate(referralId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!referral.getReceivingDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!referral.canTransitionTo(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This referral cannot move to that status");
        }
        if (nextStatus == Status.SCHEDULED) {
            if (scheduledAt == null || !scheduledAt.isAfter(Instant.now())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Enter a future specialist appointment date and time");
            }
        } else if (scheduledAt != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A scheduled date is only valid when marking the visit scheduled");
        }
        String normalizedOutcome = null;
        if (nextStatus == Status.COMPLETED) {
            if (!StringUtils.hasText(outcomeSummary) || outcomeSummary.length() > 2000) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Enter an outcome summary of at most 2000 characters");
            }
            normalizedOutcome = outcomeSummary.strip();
        } else if (outcomeSummary != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "An outcome summary is only valid when completing the referral");
        }
        Instant transitionedAt = Instant.now();
        referral.transitionTo(nextStatus, scheduledAt, normalizedOutcome, transitionedAt);
        Appointment appointment = referral.getAppointment();
        audit.record(doctorUserId, "REFERRAL_STATUS_CHANGED", "REFERRAL", referral.getId());
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.REFERRAL_STATUS_CHANGED, referral.getId());
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.REFERRAL_STATUS_CHANGED, referral.getId());
        if (nextStatus == Status.COMPLETED) {
            audit.record(doctorUserId, "REFERRAL_OUTCOME_RECORDED", "REFERRAL", referral.getId());
            notifications.send(appointment.getPatient().getId(),
                    Notification.Type.REFERRAL_OUTCOME_AVAILABLE, referral.getId());
            notifications.send(appointment.getDoctor().getUser().getId(),
                    Notification.Type.REFERRAL_OUTCOME_AVAILABLE, referral.getId());
        }
        return ReferralResponse.from(referral);
    }
}
