package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.PatientMedicalHistory;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.PatientMedicalHistoryRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PatientMedicalHistoryService {
    private final PatientMedicalHistoryRepository histories;
    private final UserAccountRepository users;
    private final AppointmentRepository appointments;
    private final AuditService audit;
    private final PatientMedicalHistoryAccessService access;

    public PatientMedicalHistoryService(PatientMedicalHistoryRepository histories, UserAccountRepository users,
                                        AppointmentRepository appointments, AuditService audit,
                                        PatientMedicalHistoryAccessService access) {
        this.histories = histories;
        this.users = users;
        this.appointments = appointments;
        this.audit = audit;
        this.access = access;
    }

    public record HistoryResponse(String allergies, String conditions) { }
    public record UpdateRequest(String allergies, String conditions) { }

    @Transactional
    public HistoryResponse get(Long patientId) {
        HistoryResponse response = readHistory(patientId);
        audit.record(patientId, "MEDICAL_HISTORY_READ", "PATIENT_MEDICAL_HISTORY", patientId);
        return response;
    }

    @Transactional
    public HistoryResponse update(Long patientId, UpdateRequest request) {
        String allergies = normalize(request.allergies());
        String conditions = normalize(request.conditions());
        PatientMedicalHistory history = histories.findByIdForUpdate(patientId).orElse(null);
        if (history != null && Objects.equals(history.getAllergies(), allergies)
                && Objects.equals(history.getConditions(), conditions)) {
            return toResponse(history);
        }
        if (history == null && allergies == null && conditions == null) {
            return emptyResponse();
        }
        if (history == null) {
            UserAccount patient = users.findById(patientId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            history = new PatientMedicalHistory(patient);
        }
        history.update(allergies, conditions);
        histories.saveAndFlush(history);
        audit.record(patientId, "MEDICAL_HISTORY_UPDATED", "PATIENT_MEDICAL_HISTORY", patientId);
        return toResponse(history);
    }

    @Transactional
    public HistoryResponse forAppointment(Long appointmentId, Authentication auth) {
        Appointment appointment = appointments.findById(appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointment.getDoctor().getUser().getId().equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if ((appointment.getStatus() != Appointment.Status.SCHEDULED
                && appointment.getStatus() != Appointment.Status.CONFIRMED)
                || !appointment.getStartsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Medical history is available only before an upcoming appointment");
        }
        Long patientId = appointment.getPatient().getId();
        access.requireActiveGrant(patientId, (Long) auth.getPrincipal());
        HistoryResponse response = readHistory(patientId);
        audit.record((Long) auth.getPrincipal(), "MEDICAL_HISTORY_READ", "PATIENT_MEDICAL_HISTORY", patientId);
        return response;
    }

    @Transactional
    public HistoryResponse forSharedPatient(Long patientId, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        access.requireActiveGrant(patientId, doctorUserId);
        HistoryResponse response = readHistory(patientId);
        audit.record(doctorUserId, "MEDICAL_HISTORY_READ", "PATIENT_MEDICAL_HISTORY", patientId);
        return response;
    }

    private HistoryResponse readHistory(Long patientId) {
        return histories.findById(patientId).map(PatientMedicalHistoryService::toResponse)
                .orElseGet(PatientMedicalHistoryService::emptyResponse);
    }

    private static HistoryResponse toResponse(PatientMedicalHistory history) {
        return new HistoryResponse(history.getAllergies(), history.getConditions());
    }

    private static HistoryResponse emptyResponse() {
        return new HistoryResponse(null, null);
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
