package com.healthcare.controller;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Prescription;
import com.healthcare.entity.Notification;
import com.healthcare.repository.PrescriptionRepository;
import com.healthcare.service.AppointmentAccess;
import com.healthcare.service.AuditService;
import com.healthcare.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/appointments/{appointmentId}/prescriptions")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class PrescriptionController {
    private final AppointmentAccess access;
    private final PrescriptionRepository prescriptions;
    private final AuditService audit;
    private final NotificationService notifications;

    public PrescriptionController(AppointmentAccess access, PrescriptionRepository prescriptions,
                                  AuditService audit, NotificationService notifications) {
        this.access = access;
        this.prescriptions = prescriptions;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record PrescriptionRequest(@NotBlank @Size(max = 200) String medication,
                                      @NotBlank @Size(max = 200) String dosage,
                                      @NotBlank @Size(max = 1000) String instructions) { }
    public record PrescriptionResponse(Long id, String medication, String dosage, String instructions) {
        static PrescriptionResponse from(Prescription p) {
            return new PrescriptionResponse(p.getId(), p.getMedication(), p.getDosage(), p.getInstructions());
        }
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PrescriptionResponse create(@PathVariable Long appointmentId, @Valid @RequestBody PrescriptionRequest request,
                                       Authentication auth) {
        Appointment appointment = access.forDoctorWrite(appointmentId, auth);
        Prescription prescription = prescriptions.save(new Prescription(appointment, request.medication().trim(),
                request.dosage().trim(), request.instructions().trim()));
        audit.record((Long) auth.getPrincipal(), "PRESCRIPTION_CREATED", "PRESCRIPTION", prescription.getId());
        notifications.send(appointment.getPatient().getId(), Notification.Type.PRESCRIPTION_ADDED, appointmentId);
        return PrescriptionResponse.from(prescription);
    }

    @GetMapping
    @Transactional
    public List<PrescriptionResponse> list(@PathVariable Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "PRESCRIPTIONS_READ", "APPOINTMENT", appointmentId);
        return prescriptions.findByAppointmentId(appointmentId).stream().map(PrescriptionResponse::from).toList();
    }
}
