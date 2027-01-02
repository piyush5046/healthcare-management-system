package com.healthcare.controller;

import com.healthcare.service.PatientTimelineService;
import com.healthcare.service.PatientTimelineService.TimelineEntry;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/patient")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class PatientTimelineController {
    private final PatientTimelineService timeline;

    public PatientTimelineController(PatientTimelineService timeline) {
        this.timeline = timeline;
    }

    @GetMapping("/timeline")
    @PreAuthorize("hasRole('PATIENT')")
    public List<TimelineEntry> patientTimeline(Authentication auth) {
        return timeline.patientTimeline(auth);
    }

    @GetMapping("/timeline/shared/{patientId}")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<TimelineEntry> sharedPatientTimeline(@PathVariable Long patientId, Authentication auth) {
        return timeline.sharedPatientTimeline(patientId, auth);
    }
}
