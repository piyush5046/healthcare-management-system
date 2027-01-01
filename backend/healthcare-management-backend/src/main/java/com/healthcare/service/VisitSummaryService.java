package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Notification;
import com.healthcare.entity.VisitSummary;
import com.healthcare.repository.VisitSummaryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class VisitSummaryService {
    public record VisitSummaryResponse(Long appointmentId, String summary, String followUpInstructions,
                                       LocalDate followUpDate, Instant createdAt, Instant updatedAt) {
        static VisitSummaryResponse from(VisitSummary summary) {
            return new VisitSummaryResponse(summary.getAppointment().getId(), summary.getSummary(),
                    summary.getFollowUpInstructions(), summary.getFollowUpDate(),
                    summary.getCreatedAt(), summary.getUpdatedAt());
        }
    }

    private final AppointmentAccess access;
    private final VisitSummaryRepository summaries;
    private final AuditService audit;
    private final NotificationService notifications;

    public VisitSummaryService(AppointmentAccess access, VisitSummaryRepository summaries,
                               AuditService audit, NotificationService notifications) {
        this.access = access;
        this.summaries = summaries;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public VisitSummaryResponse get(Long appointmentId, Authentication auth) {
        Appointment appointment = access.forParticipant(appointmentId, auth);
        requireCompleted(appointment);
        audit.record((Long) auth.getPrincipal(), "VISIT_SUMMARY_READ", "APPOINTMENT", appointmentId);
        return summaries.findByAppointmentId(appointmentId).map(VisitSummaryResponse::from).orElse(null);
    }

    @Transactional
    public VisitSummaryResponse save(Long appointmentId, String summaryText, String followUpInstructions,
                                     LocalDate followUpDate, Authentication auth) {
        Appointment appointment = access.forDoctorWrite(appointmentId, auth);
        requireCompleted(appointment);
        if (followUpDate != null && followUpDate.isBefore(LocalDate.now(ZoneOffset.UTC))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Follow-up date cannot be in the past");
        }
        String cleanSummary = summaryText.trim();
        String cleanInstructions = followUpInstructions.trim();
        var current = summaries.findByAppointmentId(appointmentId);
        if (current.isPresent()) {
            VisitSummary existing = current.get();
            if (existing.matches(cleanSummary, cleanInstructions, followUpDate)) {
                return VisitSummaryResponse.from(existing);
            }
            existing.update(cleanSummary, cleanInstructions, followUpDate);
            audit.record((Long) auth.getPrincipal(), "VISIT_SUMMARY_UPDATED", "APPOINTMENT", appointmentId);
            notifications.send(appointment.getPatient().getId(),
                    Notification.Type.VISIT_SUMMARY_AVAILABLE, appointmentId);
            return VisitSummaryResponse.from(existing);
        }

        VisitSummary created = summaries.save(
                new VisitSummary(appointment, cleanSummary, cleanInstructions, followUpDate));
        audit.record((Long) auth.getPrincipal(), "VISIT_SUMMARY_CREATED", "APPOINTMENT", appointmentId);
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.VISIT_SUMMARY_AVAILABLE, appointmentId);
        return VisitSummaryResponse.from(created);
    }

    private void requireCompleted(Appointment appointment) {
        if (appointment.getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Visit summaries are available only after the appointment is completed");
        }
    }
}
