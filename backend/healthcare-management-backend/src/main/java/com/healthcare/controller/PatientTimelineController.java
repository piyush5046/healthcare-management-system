package com.healthcare.controller;

import com.healthcare.service.PatientTimelineService;
import com.healthcare.service.PatientTimelineService.ExportFormat;
import com.healthcare.service.PatientTimelineService.FhirBundle;
import com.healthcare.service.PatientTimelineService.TimelineEntry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/patient")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class PatientTimelineController {
    public record ExportRequest(@NotNull ExportFormat format) { }

    private final PatientTimelineService timeline;

    public PatientTimelineController(PatientTimelineService timeline) {
        this.timeline = timeline;
    }

    @GetMapping("/timeline")
    @PreAuthorize("hasRole('PATIENT')")
    public List<TimelineEntry> patientTimeline(Authentication auth) {
        return timeline.patientTimeline(auth);
    }

    @PostMapping("/timeline/export")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.OK)
    public List<TimelineEntry> exportPatientTimeline(@Valid @RequestBody ExportRequest request,
                                                     Authentication auth) {
        return timeline.exportPatientTimeline(request.format(), auth);
    }

    @PostMapping("/timeline/export/fhir")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.OK)
    public FhirBundle exportFhirBundle(Authentication auth) {
        return timeline.exportFhirBundle(auth);
    }

    @GetMapping("/timeline/shared/{patientId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<TimelineEntry> sharedPatientTimeline(@PathVariable Long patientId, Authentication auth) {
        return timeline.sharedPatientTimeline(patientId, auth);
    }
}
