package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Notification;
import com.healthcare.entity.PreVisitIntake;
import com.healthcare.repository.PreVisitIntakeRepository;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PreVisitIntakeService {
    public record PreVisitIntakeResponse(Long appointmentId, String visitReason, String recentUpdates,
                                         String accessibilityNeeds, Instant createdAt, Instant updatedAt) {
        static PreVisitIntakeResponse from(PreVisitIntake intake) {
            return new PreVisitIntakeResponse(intake.getAppointment().getId(), intake.getVisitReason(),
                    intake.getRecentUpdates(), intake.getAccessibilityNeeds(), intake.getCreatedAt(),
                    intake.getUpdatedAt());
        }
    }

    private final AppointmentAccess access;
    private final PreVisitIntakeRepository intakes;
    private final AuditService audit;
    private final NotificationService notifications;

    public PreVisitIntakeService(AppointmentAccess access, PreVisitIntakeRepository intakes,
                                 AuditService audit, NotificationService notifications) {
        this.access = access;
        this.intakes = intakes;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public PreVisitIntakeResponse get(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "PRE_VISIT_INTAKE_READ", "APPOINTMENT", appointmentId);
        return intakes.findByAppointmentId(appointmentId).map(PreVisitIntakeResponse::from).orElse(null);
    }

    @Transactional
    public PreVisitIntakeResponse save(Long appointmentId, String visitReason, String recentUpdates,
                                       String accessibilityNeeds, Authentication auth) {
        Appointment appointment = access.forPatientWrite(appointmentId, auth);
        if ((appointment.getStatus() != Appointment.Status.SCHEDULED
                && appointment.getStatus() != Appointment.Status.CONFIRMED)
                || !appointment.getStartsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Pre-visit intake can be edited only before a scheduled or confirmed appointment");
        }

        String cleanReason = visitReason.trim();
        String cleanUpdates = cleanOptional(recentUpdates);
        String cleanAccessibilityNeeds = cleanOptional(accessibilityNeeds);
        var existing = intakes.findByAppointmentId(appointmentId);
        if (existing.isPresent()) {
            PreVisitIntake intake = existing.get();
            if (intake.matches(cleanReason, cleanUpdates, cleanAccessibilityNeeds)) {
                return PreVisitIntakeResponse.from(intake);
            }
            intake.update(cleanReason, cleanUpdates, cleanAccessibilityNeeds);
            audit.record((Long) auth.getPrincipal(), "PRE_VISIT_INTAKE_UPDATED", "APPOINTMENT", appointmentId);
            notifications.send(appointment.getDoctor().getUser().getId(),
                    Notification.Type.PRE_VISIT_INTAKE_AVAILABLE, appointmentId);
            return PreVisitIntakeResponse.from(intake);
        }

        PreVisitIntake intake = intakes.save(new PreVisitIntake(appointment, cleanReason, cleanUpdates,
                cleanAccessibilityNeeds));
        audit.record((Long) auth.getPrincipal(), "PRE_VISIT_INTAKE_SUBMITTED", "APPOINTMENT", appointmentId);
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.PRE_VISIT_INTAKE_AVAILABLE, appointmentId);
        return PreVisitIntakeResponse.from(intake);
    }

    private String cleanOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
