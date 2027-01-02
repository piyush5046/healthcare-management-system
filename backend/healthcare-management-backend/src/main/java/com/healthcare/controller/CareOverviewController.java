package com.healthcare.controller;

import com.healthcare.service.CareOverviewService;
import com.healthcare.service.CareOverviewService.CareAction;
import com.healthcare.service.CareOverviewService.DoctorFollowUpTask;
import com.healthcare.service.CareOverviewService.PatientCareOverview;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class CareOverviewController {
    private final CareOverviewService overview;

    public CareOverviewController(CareOverviewService overview) {
        this.overview = overview;
    }

    @GetMapping("/care-overview")
    @PreAuthorize("hasRole('PATIENT')")
    public PatientCareOverview patientOverview(Authentication auth) {
        return overview.patientOverview(auth);
    }

    @GetMapping("/doctor/follow-up-task-queue")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DoctorFollowUpTask> doctorQueue(Authentication auth) {
        return overview.doctorQueue(auth);
    }

    @GetMapping("/doctor/care-action-plan")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<CareAction> doctorActionPlan(Authentication auth) {
        return overview.doctorActionPlan(auth);
    }
}
