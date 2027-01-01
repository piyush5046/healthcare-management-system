package com.healthcare.controller;

import com.healthcare.service.PatientMedicalHistoryService;
import com.healthcare.service.PatientMedicalHistoryService.HistoryResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/appointments")
public class AppointmentMedicalHistoryController {
    private final PatientMedicalHistoryService history;

    public AppointmentMedicalHistoryController(PatientMedicalHistoryService history) {
        this.history = history;
    }

    @GetMapping("/{id}/medical-history")
    @PreAuthorize("hasRole('DOCTOR')")
    public HistoryResponse get(@PathVariable Long id, Authentication auth) {
        return history.forAppointment(id, auth);
    }
}
