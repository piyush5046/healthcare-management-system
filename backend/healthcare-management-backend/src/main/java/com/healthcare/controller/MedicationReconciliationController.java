package com.healthcare.controller;

import com.healthcare.entity.MedicationReconciliationEvent.ClinicianDecision;
import com.healthcare.entity.MedicationReconciliationEvent.PatientStatus;
import com.healthcare.service.MedicationReconciliationService;
import com.healthcare.service.MedicationReconciliationService.ReconciliationResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class MedicationReconciliationController {
    private final MedicationReconciliationService reconciliation;

    public MedicationReconciliationController(MedicationReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    public record PatientReportRequest(@NotNull PatientStatus status, @Size(max = 500) String note) { }
    public record ClinicianReviewRequest(@NotNull ClinicianDecision decision, @Size(max = 500) String note) { }

    @GetMapping("/patient/medication-reconciliation-events")
    @PreAuthorize("hasRole('PATIENT')")
    public List<ReconciliationResponse> patientHistory(Authentication auth) {
        return reconciliation.patientHistory(auth);
    }

    @GetMapping("/doctor/medication-reconciliation")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<ReconciliationResponse> doctorHistory(Authentication auth) {
        return reconciliation.doctorHistory(auth);
    }

    @PostMapping("/patient/prescriptions/{prescriptionId}/reconciliation-events")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReconciliationResponse report(@PathVariable Long prescriptionId,
                                         @Valid @RequestBody PatientReportRequest request,
                                         Authentication auth) {
        return reconciliation.report(prescriptionId, request.status(), request.note(), auth);
    }

    @PatchMapping("/doctor/medication-reconciliation/{eventId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public ReconciliationResponse review(@PathVariable Long eventId,
                                         @Valid @RequestBody ClinicianReviewRequest request,
                                         Authentication auth) {
        return reconciliation.review(eventId, request.decision(), request.note(), auth);
    }
}
