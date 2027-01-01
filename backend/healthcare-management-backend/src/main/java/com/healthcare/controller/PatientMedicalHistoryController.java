package com.healthcare.controller;

import com.healthcare.service.PatientMedicalHistoryService;
import com.healthcare.service.PatientMedicalHistoryService.HistoryResponse;
import com.healthcare.service.PatientMedicalHistoryService.UpdateRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/patients/me/medical-history")
@PreAuthorize("hasRole('PATIENT')")
public class PatientMedicalHistoryController {
    private final PatientMedicalHistoryService history;

    public PatientMedicalHistoryController(PatientMedicalHistoryService history) {
        this.history = history;
    }

    public record MedicalHistoryRequest(@Size(max = 2000) String allergies,
                                        @Size(max = 2000) String conditions) { }

    @GetMapping
    public HistoryResponse get(Authentication auth) {
        return history.get((Long) auth.getPrincipal());
    }

    @PutMapping
    public HistoryResponse update(@Valid @RequestBody MedicalHistoryRequest request, Authentication auth) {
        return history.update((Long) auth.getPrincipal(),
                new UpdateRequest(request.allergies(), request.conditions()));
    }
}
