package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Notification;
import com.healthcare.entity.PreventiveCareItem;
import com.healthcare.entity.PreventiveCareItem.Category;
import com.healthcare.entity.PreventiveCareItem.Status;
import com.healthcare.repository.PreventiveCareItemRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PreventiveCareService {
    private static final int PATIENT_LIST_LIMIT = 100;

    public record PreventiveCareResponse(Long id, Long appointmentId, Long patientId, String doctorName,
                                         Category category, String title, LocalDate dueDate, Status status,
                                         Instant createdAt, Instant updatedAt) {
        static PreventiveCareResponse from(PreventiveCareItem item) {
            Appointment appointment = item.getAppointment();
            return new PreventiveCareResponse(item.getId(), appointment.getId(),
                    appointment.getPatient().getId(), appointment.getDoctor().getName(), item.getCategory(),
                    item.getTitle(), item.getDueDate(), item.getStatus(), item.getCreatedAt(), item.getUpdatedAt());
        }
    }

    private final AppointmentAccess access;
    private final PreventiveCareItemRepository items;
    private final AuditService audit;
    private final NotificationService notifications;

    public PreventiveCareService(AppointmentAccess access, PreventiveCareItemRepository items,
                                 AuditService audit, NotificationService notifications) {
        this.access = access;
        this.items = items;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<PreventiveCareResponse> forAppointment(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "PREVENTIVE_CARE_READ", "APPOINTMENT", appointmentId);
        return items.findByAppointmentIdOrderByDueDateAscIdAsc(appointmentId).stream()
                .map(PreventiveCareResponse::from).toList();
    }

    @Transactional
    public List<PreventiveCareResponse> forPatient(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        List<PreventiveCareItem> records = items.findByAppointmentPatientIdOrderByDueDateAscIdAsc(
                patientId, PageRequest.of(0, PATIENT_LIST_LIMIT));
        records.forEach(item -> audit.record(patientId, "PATIENT_PREVENTIVE_CARE_READ",
                "PREVENTIVE_CARE_ITEM", item.getId()));
        return records.stream().map(PreventiveCareResponse::from).toList();
    }

    @Transactional
    public PreventiveCareResponse create(Long appointmentId, Category category, String title,
                                         LocalDate dueDate, Authentication auth) {
        Appointment appointment = access.forDoctorWrite(appointmentId, auth);
        if (dueDate.isBefore(LocalDate.now(ZoneOffset.UTC))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Due date cannot be in the past");
        }
        PreventiveCareItem item = items.save(new PreventiveCareItem(
                appointment, category, title.trim(), dueDate));
        audit.record((Long) auth.getPrincipal(), "PREVENTIVE_CARE_ADDED",
                "PREVENTIVE_CARE_ITEM", item.getId());
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.PREVENTIVE_CARE_ADDED, appointment.getId());
        return PreventiveCareResponse.from(item);
    }

    @Transactional
    public PreventiveCareResponse changeStatus(Long itemId, Status nextStatus, Authentication auth) {
        PreventiveCareItem item = items.findByIdForUpdate(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = item.getAppointment();
        if (!appointment.getPatient().getId().equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!item.canTransitionTo(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This preventive-care item cannot move to that status");
        }
        item.transitionTo(nextStatus);
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PREVENTIVE_CARE_STATUS_CHANGED", "PREVENTIVE_CARE_ITEM", item.getId());
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.PREVENTIVE_CARE_STATUS_CHANGED, appointment.getId());
        return PreventiveCareResponse.from(item);
    }
}
