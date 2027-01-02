package com.healthcare.service;

import com.healthcare.entity.AllergyReconciliationEvent;
import com.healthcare.entity.AllergyReconciliationEvent.ClinicianDecision;
import com.healthcare.entity.AllergyReconciliationEvent.ReportType;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.Notification;
import com.healthcare.entity.PatientMedicalHistory;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AllergyReconciliationEventRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.PatientMedicalHistoryRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AllergyReconciliationService {
    private static final int HISTORY_LIMIT = 100;
    private static final int ALLERGEN_LIMIT = 200;
    private static final int DETAILS_LIMIT = 500;
    private static final int ALLERGIES_LIMIT = 2000;

    public record ReconciliationResponse(Long id, Long patientId, Long doctorId, String doctorName,
                                         ReportType reportType, String allergen, String patientDetails,
                                         String allergiesAtReport, Instant reportedAt,
                                         ClinicianDecision clinicianDecision, String clinicianNote,
                                         String clinicianConfirmedAllergies, Instant reviewedAt) {
        static ReconciliationResponse from(AllergyReconciliationEvent event) {
            return new ReconciliationResponse(event.getId(), event.getPatient().getId(), event.getDoctor().getId(),
                    event.getDoctor().getName(), event.getReportType(), event.getAllergen(),
                    event.getPatientDetails(), event.getAllergiesAtReport(), event.getReportedAt(),
                    event.getClinicianDecision(), event.getClinicianNote(),
                    event.getClinicianConfirmedAllergies(), event.getReviewedAt());
        }
    }

    private final AllergyReconciliationEventRepository events;
    private final DoctorRepository doctors;
    private final UserAccountRepository users;
    private final PatientMedicalHistoryRepository histories;
    private final PatientMedicalHistoryAccessService access;
    private final AuditService audit;
    private final NotificationService notifications;

    public AllergyReconciliationService(AllergyReconciliationEventRepository events, DoctorRepository doctors,
                                        UserAccountRepository users, PatientMedicalHistoryRepository histories,
                                        PatientMedicalHistoryAccessService access, AuditService audit,
                                        NotificationService notifications) {
        this.events = events;
        this.doctors = doctors;
        this.users = users;
        this.histories = histories;
        this.access = access;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<ReconciliationResponse> patientHistory(Long patientId) {
        audit.record(patientId, "ALLERGY_RECONCILIATIONS_READ", "USER_ACCOUNT", patientId);
        return events.findByPatient_IdOrderByReportedAtDescIdDesc(patientId, PageRequest.of(0, HISTORY_LIMIT))
                .stream().map(ReconciliationResponse::from).toList();
    }

    @Transactional
    public ReconciliationResponse report(Long patientId, Long doctorId, ReportType reportType, String allergen,
                                         String patientDetails, Authentication auth) {
        if (!patientId.equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (reportType == null || !StringUtils.hasText(allergen) || allergen.length() > ALLERGEN_LIMIT
                || (patientDetails != null && patientDetails.length() > DETAILS_LIMIT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a valid allergy report");
        }
        Doctor doctor = doctors.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.requireActiveGrant(patientId, doctor.getUser().getId());
        UserAccount patient = users.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String details = normalize(patientDetails);
        String currentAllergies = histories.findById(patientId)
                .map(PatientMedicalHistory::getAllergies).orElse(null);
        AllergyReconciliationEvent event = events.save(new AllergyReconciliationEvent(
                patient, doctor, reportType, allergen.strip(), details, currentAllergies, Instant.now()));
        audit.record(patientId, "ALLERGY_RECONCILIATION_REPORTED",
                "ALLERGY_RECONCILIATION_EVENT", event.getId());
        notifications.send(doctor.getUser().getId(), Notification.Type.ALLERGY_REPORT_SUBMITTED, event.getId());
        return ReconciliationResponse.from(event);
    }

    @Transactional
    public List<ReconciliationResponse> doctorHistory(Long patientId, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        access.requireActiveGrant(patientId, doctorUserId);
        audit.record(doctorUserId, "ALLERGY_RECONCILIATIONS_READ", "USER_ACCOUNT", doctorUserId);
        return events.findByDoctor_User_IdAndPatient_IdOrderByReportedAtDescIdDesc(
                        doctorUserId, patientId, PageRequest.of(0, HISTORY_LIMIT))
                .stream().map(ReconciliationResponse::from).toList();
    }

    @Transactional
    public ReconciliationResponse review(Long eventId, ClinicianDecision decision, String note,
                                         String expectedAllergies, String updatedAllergies, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        AllergyReconciliationEvent event = events.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!event.getDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Long patientId = event.getPatient().getId();
        access.requireActiveGrant(patientId, doctorUserId);
        if (event.getReviewedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This allergy report has already been reviewed");
        }
        if (decision == null || (note != null && note.length() > DETAILS_LIMIT)
                || (expectedAllergies != null && expectedAllergies.length() > ALLERGIES_LIMIT)
                || (updatedAllergies != null && updatedAllergies.length() > ALLERGIES_LIMIT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid decision and allergy list");
        }
        if (decision == ClinicianDecision.FOLLOW_UP_REQUIRED && !StringUtils.hasText(note)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A follow-up note is required for this decision");
        }
        String confirmedAllergies = null;
        if (decision == ClinicianDecision.CONFIRMED) {
            if (expectedAllergies == null || updatedAllergies == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Refresh and enter the allergy list to save with this confirmation");
            }
            String normalizedAllergies = normalize(updatedAllergies);
            PatientMedicalHistory history = histories.findByIdForUpdate(patientId).orElse(null);
            String currentAllergies = history == null ? null : history.getAllergies();
            if (!Objects.equals(currentAllergies, normalize(expectedAllergies))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "The patient's allergy list changed since you loaded it; refresh before confirming");
            }
            confirmedAllergies = normalizedAllergies;
            if (!Objects.equals(currentAllergies, normalizedAllergies)) {
                if (history == null) {
                    UserAccount patient = users.findById(patientId)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                    history = new PatientMedicalHistory(patient);
                }
                history.update(normalizedAllergies, history.getConditions());
                histories.saveAndFlush(history);
                audit.record(doctorUserId, "MEDICAL_HISTORY_UPDATED", "PATIENT_MEDICAL_HISTORY", patientId);
            }
        }
        event.review(decision, normalize(note), confirmedAllergies, Instant.now());
        audit.record(doctorUserId, "ALLERGY_RECONCILIATION_REVIEWED",
                "ALLERGY_RECONCILIATION_EVENT", event.getId());
        notifications.send(patientId, Notification.Type.ALLERGY_REPORT_REVIEWED, event.getId());
        return ReconciliationResponse.from(event);
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.strip();
        return normalized.isEmpty() ? null : normalized;
    }
}
