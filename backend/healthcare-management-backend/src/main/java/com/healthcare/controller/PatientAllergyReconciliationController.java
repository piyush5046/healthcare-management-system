package com.healthcare.controller;

import com.healthcare.entity.AllergyReconciliationEvent.ClinicianDecision;
import com.healthcare.entity.AllergyReconciliationEvent.ReportType;
import com.healthcare.service.AllergyReconciliationService;
import com.healthcare.service.AllergyReconciliationService.ReconciliationResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
public class PatientAllergyReconciliationController {
    private final AllergyReconciliationService reconciliation;

    public PatientAllergyReconciliationController(AllergyReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    public record PatientReportRequest(@NotNull Long doctorId, @NotNull ReportType reportType,
                                       @NotBlank @Size(max = 200) String allergen,
                                       @Size(max = 500) String details) { }
    public record ClinicianReviewRequest(@NotNull ClinicianDecision decision,
                                         @Size(max = 500) String note,
                                         @Size(max = 2000) String expectedAllergies,
                                         @Size(max = 2000) String updatedAllergies) { }

    @GetMapping("/patients/me/medical-history/allergy-reconciliation")
    @PreAuthorize("hasRole('PATIENT')")
    public List<ReconciliationResponse> patientHistory(Authentication auth) {
        return reconciliation.patientHistory((Long) auth.getPrincipal());
    }

    @PostMapping("/patients/me/medical-history/allergy-reconciliation")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReconciliationResponse report(@Valid @RequestBody PatientReportRequest request, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        return reconciliation.report(patientId, request.doctorId(), request.reportType(), request.allergen(),
                request.details(), auth);
    }

    @GetMapping("/doctors/me/patients/{patientId}/allergy-reconciliation")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<ReconciliationResponse> doctorHistory(@PathVariable Long patientId, Authentication auth) {
        return reconciliation.doctorHistory(patientId, auth);
    }

    @PatchMapping("/doctors/me/allergy-reconciliation/{eventId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public ReconciliationResponse review(@PathVariable Long eventId,
                                         @Valid @RequestBody ClinicianReviewRequest request,
                                         Authentication auth) {
        return reconciliation.review(eventId, request.decision(), request.note(),
                request.expectedAllergies(), request.updatedAllergies(), auth);
    }
}
