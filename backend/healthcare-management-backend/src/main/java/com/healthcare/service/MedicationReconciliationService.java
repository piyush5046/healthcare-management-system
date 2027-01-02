package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.MedicationReconciliationEvent;
import com.healthcare.entity.MedicationReconciliationEvent.ClinicianDecision;
import com.healthcare.entity.MedicationReconciliationEvent.PatientStatus;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Prescription;
import com.healthcare.repository.MedicationReconciliationEventRepository;
import com.healthcare.repository.PrescriptionRepository;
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
public class MedicationReconciliationService {
    private static final int HISTORY_LIMIT = 100;

    public record ReconciliationResponse(Long id, Long prescriptionId, Long appointmentId, Long patientId,
                                         String medication, String dosage, PatientStatus patientStatus,
                                         String patientNote, Instant reportedAt, ClinicianDecision clinicianDecision,
                                         String clinicianNote, Instant reviewedAt) {
        static ReconciliationResponse from(MedicationReconciliationEvent event) {
            Prescription prescription = event.getPrescription();
            Appointment appointment = prescription.getAppointment();
            return new ReconciliationResponse(event.getId(), prescription.getId(), appointment.getId(),
                    appointment.getPatient().getId(), prescription.getMedication(), prescription.getDosage(),
                    event.getPatientStatus(), event.getPatientNote(), event.getReportedAt(),
                    event.getClinicianDecision(), event.getClinicianNote(), event.getReviewedAt());
        }
    }

    private final MedicationReconciliationEventRepository events;
    private final PrescriptionRepository prescriptions;
    private final AuditService audit;
    private final NotificationService notifications;

    public MedicationReconciliationService(MedicationReconciliationEventRepository events,
                                           PrescriptionRepository prescriptions, AuditService audit,
                                           NotificationService notifications) {
        this.events = events;
        this.prescriptions = prescriptions;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<ReconciliationResponse> patientHistory(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_MEDICATION_RECONCILIATIONS_READ", "USER_ACCOUNT", patientId);
        return events.findByPrescriptionAppointmentPatientIdOrderByReportedAtDescIdDesc(
                        patientId, PageRequest.of(0, HISTORY_LIMIT))
                .stream().map(ReconciliationResponse::from).toList();
    }

    @Transactional
    public List<ReconciliationResponse> doctorHistory(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        audit.record(doctorUserId, "DOCTOR_MEDICATION_RECONCILIATIONS_READ", "USER_ACCOUNT", doctorUserId);
        return events.findForDoctor(doctorUserId, PageRequest.of(0, HISTORY_LIMIT))
                .stream().map(ReconciliationResponse::from).toList();
    }

    @Transactional
    public ReconciliationResponse report(Long prescriptionId, PatientStatus patientStatus, String note,
                                         Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        if (patientStatus == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a medication status");
        }
        Prescription prescription = prescriptions.findByIdForUpdate(prescriptionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = prescription.getAppointment();
        if (!appointment.getPatient().getId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (events.existsByPrescription_IdAndReviewedAtIsNull(prescriptionId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A medication status report is already awaiting review");
        }
        if (note != null && note.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The patient note must be at most 500 characters");
        }
        String patientNote = StringUtils.hasText(note) ? note.strip() : null;
        MedicationReconciliationEvent event = events.save(new MedicationReconciliationEvent(
                prescription, patientStatus, patientNote, Instant.now()));
        audit.record(patientId, "MEDICATION_RECONCILIATION_REPORTED", "MED_RECONCILIATION_EVENT", event.getId());
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.MED_RECONCILIATION_REPORTED, event.getId());
        return ReconciliationResponse.from(event);
    }

    @Transactional
    public ReconciliationResponse review(Long eventId, ClinicianDecision decision, String note,
                                         Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        MedicationReconciliationEvent event = events.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Appointment appointment = event.getPrescription().getAppointment();
        if (!appointment.getDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (event.getReviewedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This medication report has already been reviewed");
        }
        if (decision == null || (note != null && note.length() > 500)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid decision and note of at most 500 characters");
        }
        if (decision == ClinicianDecision.FOLLOW_UP_REQUIRED && !StringUtils.hasText(note)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A follow-up note is required for this decision");
        }
        String clinicianNote = StringUtils.hasText(note) ? note.strip() : null;
        event.review(decision, clinicianNote, Instant.now());
        audit.record(doctorUserId, "MEDICATION_RECONCILIATION_REVIEWED",
                "MED_RECONCILIATION_EVENT", event.getId());
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.MED_RECONCILIATION_REVIEWED, event.getId());
        return ReconciliationResponse.from(event);
    }
}
