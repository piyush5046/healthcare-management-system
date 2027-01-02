package com.healthcare.service;

import com.healthcare.entity.Doctor;
import com.healthcare.entity.PatientMedicalHistoryAccessGrant;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.PatientMedicalHistoryAccessGrantRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PatientMedicalHistoryAccessService {
    private static final int MAX_GRANT_DAYS = 90;

    public record GrantResponse(Long id, Long doctorId, String doctorName, Instant grantedAt, Instant expiresAt,
                                Instant revokedAt, String status) { }
    public record SharedPatientResponse(Long patientId, Instant grantedAt, Instant expiresAt) { }

    private final PatientMedicalHistoryAccessGrantRepository grants;
    private final DoctorRepository doctors;
    private final UserAccountRepository users;
    private final AuditService audit;

    public PatientMedicalHistoryAccessService(PatientMedicalHistoryAccessGrantRepository grants,
                                              DoctorRepository doctors, UserAccountRepository users,
                                              AuditService audit) {
        this.grants = grants;
        this.doctors = doctors;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<GrantResponse> listForPatient(Long patientId) {
        Instant now = Instant.now();
        return grants.findByPatient_IdOrderByGrantedAtDescIdDesc(patientId).stream()
                .map(grant -> response(grant, now)).toList();
    }

    @Transactional
    public GrantResponse grant(Long patientId, Long doctorId, int durationDays) {
        if (durationDays < 1 || durationDays > MAX_GRANT_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Access duration must be between 1 and 90 days");
        }
        Doctor doctor = doctors.findByIdForUpdate(doctorId)
                .filter(value -> value.getUser().isAccountActive())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Instant now = Instant.now();
        if (grants.existsByPatient_IdAndDoctor_IdAndRevokedAtIsNullAndExpiresAtAfter(patientId, doctorId, now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Active access already exists for this doctor");
        }
        var patient = users.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        PatientMedicalHistoryAccessGrant grant = grants.saveAndFlush(new PatientMedicalHistoryAccessGrant(
                patient, doctor, now, now.plus(durationDays, ChronoUnit.DAYS)));
        audit.record(patientId, "MEDICAL_HISTORY_ACCESS_GRANTED", "MEDICAL_HISTORY_ACCESS_GRANT", grant.getId());
        return response(grant, now);
    }

    @Transactional
    public void revoke(Long patientId, Long grantId) {
        PatientMedicalHistoryAccessGrant grant = grants.findByIdAndPatient_Id(grantId, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (grant.getRevokedAt() == null) {
            grant.revoke(Instant.now());
            grants.saveAndFlush(grant);
            audit.record(patientId, "MEDICAL_HISTORY_ACCESS_REVOKED",
                    "MEDICAL_HISTORY_ACCESS_GRANT", grant.getId());
        }
    }

    @Transactional(readOnly = true)
    public List<SharedPatientResponse> listForDoctor(Long doctorUserId) {
        Instant now = Instant.now();
        return grants.findActiveForDoctor(doctorUserId, now).stream()
                .map(grant -> new SharedPatientResponse(grant.getPatient().getId(),
                        grant.getGrantedAt(), grant.getExpiresAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public void requireActiveGrant(Long patientId, Long doctorUserId) {
        if (!grants.existsByPatient_IdAndDoctor_User_IdAndRevokedAtIsNullAndExpiresAtAfter(
                patientId, doctorUserId, Instant.now())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static GrantResponse response(PatientMedicalHistoryAccessGrant grant, Instant now) {
        String status = grant.getRevokedAt() != null ? "REVOKED"
                : grant.getExpiresAt().isAfter(now) ? "ACTIVE" : "EXPIRED";
        return new GrantResponse(grant.getId(), grant.getDoctor().getId(), grant.getDoctor().getName(),
                grant.getGrantedAt(), grant.getExpiresAt(), grant.getRevokedAt(), status);
    }
}
