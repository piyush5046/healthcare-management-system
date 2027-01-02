package com.healthcare.controller;

import com.healthcare.entity.MedicationDoseEvent;
import com.healthcare.service.MedicationAdherenceService;
import com.healthcare.service.MedicationAdherenceService.DoseResponse;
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
public class MedicationAdherenceController {
    private final MedicationAdherenceService adherence;

    public MedicationAdherenceController(MedicationAdherenceService adherence) {
        this.adherence = adherence;
    }

    public record DoseStatusRequest(@NotNull MedicationDoseEvent.Status status) { }
    public record DoseReviewRequest(@NotBlank @Size(max = 500) String note) { }

    @GetMapping("/patient/medication-dose-events")
    @PreAuthorize("hasRole('PATIENT')")
    public List<DoseResponse> patientHistory(Authentication auth) {
        return adherence.patientHistory(auth);
    }

    @GetMapping("/doctor/medication-adherence")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DoseResponse> doctorHistory(Authentication auth) {
        return adherence.doctorHistory(auth);
    }

    @PostMapping("/patient/prescriptions/{prescriptionId}/dose-events")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public DoseResponse record(@PathVariable Long prescriptionId,
                               @Valid @RequestBody DoseStatusRequest request,
                               Authentication auth) {
        return adherence.record(prescriptionId, request.status(), auth);
    }

    @PatchMapping("/doctor/medication-adherence/{eventId}/review")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoseResponse review(@PathVariable Long eventId,
                               @Valid @RequestBody DoseReviewRequest request,
                               Authentication auth) {
        return adherence.review(eventId, request.note(), auth);
    }
}
