package com.healthcare.controller;

import com.healthcare.service.PatientMedicalHistoryService;
import com.healthcare.service.PatientMedicalHistoryService.HistoryResponse;
import com.healthcare.service.PatientMedicalHistoryService.UpdateRequest;
import com.healthcare.service.PatientMedicalHistoryAccessService;
import com.healthcare.service.PatientMedicalHistoryAccessService.GrantResponse;
import com.healthcare.repository.AuditEventRepository;
import com.healthcare.repository.AuditEventRepository.PatientAccessActivity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/patients/me/medical-history")
@PreAuthorize("hasRole('PATIENT')")
public class PatientMedicalHistoryController {
    private final PatientMedicalHistoryService history;
    private final PatientMedicalHistoryAccessService access;
    private final AuditEventRepository events;

    public PatientMedicalHistoryController(PatientMedicalHistoryService history,
                                           PatientMedicalHistoryAccessService access,
                                           AuditEventRepository events) {
        this.history = history;
        this.access = access;
        this.events = events;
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

    public record AccessActivityResponse(Long id, Long doctorId, String doctorName,
                                         String type, Instant accessedAt) { }
    public record AccessActivityPage(List<AccessActivityResponse> content, int page, int totalPages,
                                     long totalElements) { }

    @GetMapping("/access-activity")
    public ResponseEntity<AccessActivityPage> accessActivity(Authentication auth,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || (doctorId != null && doctorId < 1)
                || (type != null && !type.equals("MEDICAL_HISTORY") && !type.equals("TIMELINE"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid access activity filters");
        }
        String action = type == null ? null : type.equals("MEDICAL_HISTORY")
                ? "MEDICAL_HISTORY_READ" : "SHARED_PATIENT_HEALTH_TIMELINE_READ";
        Page<PatientAccessActivity> result = events.findPatientAccessActivity(
                (Long) auth.getPrincipal(), doctorId, action, PageRequest.of(page, 20));
        List<AccessActivityResponse> content = result.getContent().stream()
                .map(event -> new AccessActivityResponse(event.getId(), event.getDoctorId(), event.getDoctorName(),
                        event.getAction().equals("MEDICAL_HISTORY_READ") ? "MEDICAL_HISTORY" : "TIMELINE",
                        event.getCreatedAt()))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new AccessActivityPage(content, result.getNumber(), result.getTotalPages(),
                        result.getTotalElements()));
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
