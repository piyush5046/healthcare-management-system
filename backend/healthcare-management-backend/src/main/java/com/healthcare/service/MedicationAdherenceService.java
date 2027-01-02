package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.MedicationDoseEvent;
import com.healthcare.entity.MedicationDoseEvent.Status;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Prescription;
import com.healthcare.repository.MedicationDoseEventRepository;
import com.healthcare.repository.PrescriptionRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MedicationAdherenceService {
    private static final int PATIENT_DOSE_LIMIT = 100;
    private static final int DOCTOR_DOSE_LIMIT = 100;

    public record DoseResponse(Long id, Long prescriptionId, Long appointmentId, Long patientId,
                               String medication, String dosage, Instant loggedAt, Status status,
                               Instant reviewedAt, String reviewNote) {
        static DoseResponse from(MedicationDoseEvent event) {
            Prescription prescription = event.getPrescription();
            Appointment appointment = prescription.getAppointment();
            return new DoseResponse(event.getId(), prescription.getId(), appointment.getId(),
                    appointment.getPatient().getId(), prescription.getMedication(), prescription.getDosage(),
                    event.getLoggedAt(), event.getStatus(), event.getReviewedAt(), event.getReviewNote());
        }
    }

    private final MedicationDoseEventRepository events;
    private final PrescriptionRepository prescriptions;
    private final AuditService audit;
    private final NotificationService notifications;

    public MedicationAdherenceService(MedicationDoseEventRepository events, PrescriptionRepository prescriptions,
                                      AuditService audit, NotificationService notifications) {
        this.events = events;
        this.prescriptions = prescriptions;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<DoseResponse> patientHistory(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_MEDICATION_DOSES_READ", "USER_ACCOUNT", patientId);
        return events.findByPrescriptionAppointmentPatientIdOrderByLoggedAtDescIdDesc(
                        patientId, PageRequest.of(0, PATIENT_DOSE_LIMIT))
                .stream().map(DoseResponse::from).toList();
    }

    @Transactional
    public List<DoseResponse> doctorHistory(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        audit.record(doctorUserId, "DOCTOR_MEDICATION_DOSES_READ", "USER_ACCOUNT", doctorUserId);
        return events.findForDoctor(doctorUserId, PageRequest.of(0, DOCTOR_DOSE_LIMIT))
                .stream().map(DoseResponse::from).toList();
    }

    @Transactional
    public DoseResponse record(Long prescriptionId, Status status, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        if (status != Status.TAKEN && status != Status.MISSED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose TAKEN or MISSED");
        }
        Prescription prescription = prescriptions.findByIdForUpdate(prescriptionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = prescription.getAppointment();
        if (!appointment.getPatient().getId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        MedicationDoseEvent event = events.save(new MedicationDoseEvent(prescription, status, Instant.now()));
        audit.record(patientId, "MEDICATION_DOSE_" + status.name(), "MEDICATION_DOSE_EVENT", event.getId());
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.MEDICATION_DOSE_REPORTED, event.getId());
        return DoseResponse.from(event);
    }

    @Transactional
    public DoseResponse review(Long eventId, String note, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        MedicationDoseEvent event = events.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = event.getPrescription().getAppointment();
        if (!appointment.getDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (event.getReviewedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This dose report has already been reviewed");
        }
        if (!StringUtils.hasText(note) || note.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A follow-up note of at most 500 characters is required");
        }
        event.review(note.strip(), Instant.now());
        audit.record(doctorUserId, "MEDICATION_DOSE_REVIEWED", "MEDICATION_DOSE_EVENT", event.getId());
        notifications.send(appointment.getPatient().getId(), Notification.Type.MEDICATION_DOSE_REVIEWED, event.getId());
        return DoseResponse.from(event);
    }
}
