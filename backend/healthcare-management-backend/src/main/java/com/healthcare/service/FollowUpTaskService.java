package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.FollowUpTask;
import com.healthcare.entity.Notification;
import com.healthcare.repository.FollowUpTaskRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FollowUpTaskService {
    public record FollowUpTaskResponse(Long id, Long appointmentId, String title, String description,
                                       LocalDate dueDate, FollowUpTask.Status status, Instant createdAt,
                                       Instant updatedAt, Instant completedAt) {
        static FollowUpTaskResponse from(FollowUpTask task) {
            return new FollowUpTaskResponse(task.getId(), task.getAppointment().getId(), task.getTitle(),
                    task.getDescription(), task.getDueDate(), task.getStatus(), task.getCreatedAt(),
                    task.getUpdatedAt(), task.getCompletedAt());
        }
    }

    private final AppointmentAccess access;
    private final FollowUpTaskRepository tasks;
    private final AuditService audit;
    private final NotificationService notifications;

    public FollowUpTaskService(AppointmentAccess access, FollowUpTaskRepository tasks,
                               AuditService audit, NotificationService notifications) {
        this.access = access;
        this.tasks = tasks;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<FollowUpTaskResponse> list(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "FOLLOW_UP_TASKS_READ", "APPOINTMENT", appointmentId);
        return tasks.findByAppointmentIdOrderByDueDateAscIdAsc(appointmentId)
                .stream().map(FollowUpTaskResponse::from).toList();
    }

    @Transactional
    public FollowUpTaskResponse create(Long appointmentId, String title, String description,
                                       LocalDate dueDate, Authentication auth) {
        Appointment appointment = access.forDoctorWrite(appointmentId, auth);
        requireCompleted(appointment);
        if (dueDate.isBefore(LocalDate.now(ZoneOffset.UTC))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Due date cannot be in the past");
        }

        String cleanDescription = description == null || description.isBlank() ? null : description.trim();
        FollowUpTask task = tasks.save(new FollowUpTask(
                appointment, title.trim(), cleanDescription, dueDate));
        audit.record((Long) auth.getPrincipal(), "FOLLOW_UP_TASK_CREATED", "APPOINTMENT", appointmentId);
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.FOLLOW_UP_TASK_ASSIGNED, appointmentId);
        return FollowUpTaskResponse.from(task);
    }

    @Transactional
    public FollowUpTaskResponse changeStatus(Long appointmentId, Long taskId, FollowUpTask.Status status,
                                             Authentication auth) {
        boolean doctor = hasRole(auth, "DOCTOR");
        Appointment appointment = doctor
                ? access.forDoctorWrite(appointmentId, auth)
                : access.forParticipant(appointmentId, auth);
        requireCompleted(appointment);

        FollowUpTask task = tasks.findByIdAndAppointmentIdForUpdate(taskId, appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ((doctor && status != FollowUpTask.Status.OPEN)
                || (!doctor && status == FollowUpTask.Status.OPEN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid follow-up task status");
        }
        if (task.getStatus() == status) {
            return FollowUpTaskResponse.from(task);
        }

        task.changeStatus(status, Instant.now().truncatedTo(ChronoUnit.MICROS));
        if (doctor) {
            audit.record((Long) auth.getPrincipal(), "FOLLOW_UP_TASK_REOPENED", "APPOINTMENT", appointmentId);
            notifications.send(appointment.getPatient().getId(),
                    Notification.Type.FOLLOW_UP_TASK_REOPENED, appointmentId);
        } else if (status == FollowUpTask.Status.COMPLETED) {
            audit.record((Long) auth.getPrincipal(), "FOLLOW_UP_TASK_COMPLETED", "APPOINTMENT", appointmentId);
            notifications.send(appointment.getDoctor().getUser().getId(),
                    Notification.Type.FOLLOW_UP_TASK_COMPLETED, appointmentId);
        } else {
            audit.record((Long) auth.getPrincipal(), "FOLLOW_UP_TASK_HELP_REQUESTED", "APPOINTMENT", appointmentId);
            notifications.send(appointment.getDoctor().getUser().getId(),
                    Notification.Type.FOLLOW_UP_TASK_HELP_REQUESTED, appointmentId);
        }
        return FollowUpTaskResponse.from(task);
    }

    private void requireCompleted(Appointment appointment) {
        if (appointment.getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Follow-up tasks are available only after the appointment is completed");
        }
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(authority ->
                authority.getAuthority().equals("ROLE_" + role));
    }
}
