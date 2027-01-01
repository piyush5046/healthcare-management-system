package com.healthcare.controller;

import com.healthcare.service.VisitSummaryService;
import com.healthcare.service.VisitSummaryService.VisitSummaryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/appointments/{appointmentId}/visit-summary")
public class VisitSummaryController {
    private final VisitSummaryService summaries;

    public VisitSummaryController(VisitSummaryService summaries) {
        this.summaries = summaries;
    }

    public record VisitSummaryRequest(@NotBlank @Size(max = 5000) String summary,
                                      @NotBlank @Size(max = 5000) String followUpInstructions,
                                      LocalDate followUpDate) { }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public ResponseEntity<VisitSummaryResponse> get(@PathVariable Long appointmentId, Authentication auth) {
        VisitSummaryResponse response = summaries.get(appointmentId, auth);
        return response == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(response);
    }

    @PutMapping
    @PreAuthorize("hasRole('DOCTOR')")
    public VisitSummaryResponse save(@PathVariable Long appointmentId,
                                     @Valid @RequestBody VisitSummaryRequest request, Authentication auth) {
        return summaries.save(appointmentId, request.summary(), request.followUpInstructions(),
                request.followUpDate(), auth);
    }
}
