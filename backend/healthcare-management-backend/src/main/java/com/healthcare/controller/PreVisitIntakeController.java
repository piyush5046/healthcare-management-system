package com.healthcare.controller;

import com.healthcare.service.PreVisitIntakeService;
import com.healthcare.service.PreVisitIntakeService.PreVisitIntakeResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/appointments/{appointmentId}/pre-visit-intake")
public class PreVisitIntakeController {
    private final PreVisitIntakeService intakes;

    public PreVisitIntakeController(PreVisitIntakeService intakes) {
        this.intakes = intakes;
    }

    public record PreVisitIntakeRequest(@NotBlank @Size(max = 1000) String visitReason,
                                        @Size(max = 3000) String recentUpdates,
                                        @Size(max = 1000) String accessibilityNeeds) { }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public ResponseEntity<PreVisitIntakeResponse> get(@PathVariable Long appointmentId,
                                                       Authentication auth) {
        PreVisitIntakeResponse response = intakes.get(appointmentId, auth);
        return response == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(response);
    }

    @PutMapping
    @PreAuthorize("hasRole('PATIENT')")
    public PreVisitIntakeResponse save(@PathVariable Long appointmentId,
                                       @Valid @RequestBody PreVisitIntakeRequest request,
                                       Authentication auth) {
        return intakes.save(appointmentId, request.visitReason(), request.recentUpdates(),
                request.accessibilityNeeds(), auth);
    }
}
