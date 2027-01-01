package com.healthcare.controller;

import com.healthcare.service.PatientMedicalHistoryService;
import com.healthcare.service.PatientMedicalHistoryService.HistoryResponse;
import com.healthcare.service.PatientMedicalHistoryService.UpdateRequest;
import com.healthcare.service.PatientMedicalHistoryAccessService;
import com.healthcare.service.PatientMedicalHistoryAccessService.GrantResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/patients/me/medical-history")
@PreAuthorize("hasRole('PATIENT')")
public class PatientMedicalHistoryController {
    private final PatientMedicalHistoryService history;
    private final PatientMedicalHistoryAccessService access;

    public PatientMedicalHistoryController(PatientMedicalHistoryService history,
                                           PatientMedicalHistoryAccessService access) {
        this.history = history;
        this.access = access;
    }

    public record MedicalHistoryRequest(@Size(max = 2000) String allergies,
                                        @Size(max = 2000) String conditions) { }
    public record GrantRequest(@NotNull Long doctorId, @NotNull @Min(1) @Max(90) Integer durationDays) { }

    @GetMapping
    public HistoryResponse get(Authentication auth) {
        return history.get((Long) auth.getPrincipal());
    }

    @PutMapping
    public HistoryResponse update(@Valid @RequestBody MedicalHistoryRequest request, Authentication auth) {
        return history.update((Long) auth.getPrincipal(),
                new UpdateRequest(request.allergies(), request.conditions()));
    }

    @GetMapping("/access-grants")
    public List<GrantResponse> accessGrants(Authentication auth) {
        return access.listForPatient((Long) auth.getPrincipal());
    }

    @PostMapping("/access-grants")
    @ResponseStatus(HttpStatus.CREATED)
    public GrantResponse grantAccess(@Valid @RequestBody GrantRequest request, Authentication auth) {
        return access.grant((Long) auth.getPrincipal(), request.doctorId(), request.durationDays());
    }

    @DeleteMapping("/access-grants/{grantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeAccess(@PathVariable Long grantId, Authentication auth) {
        access.revoke((Long) auth.getPrincipal(), grantId);
    }
}
