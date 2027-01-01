package com.healthcare.controller;

import com.healthcare.service.PatientMedicalHistoryAccessService;
import com.healthcare.service.PatientMedicalHistoryAccessService.SharedPatientResponse;
import com.healthcare.service.PatientMedicalHistoryService;
import com.healthcare.service.PatientMedicalHistoryService.HistoryResponse;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/doctors/me")
@PreAuthorize("hasRole('DOCTOR')")
public class SharedMedicalHistoryController {
    private final PatientMedicalHistoryAccessService access;
    private final PatientMedicalHistoryService history;

    public SharedMedicalHistoryController(PatientMedicalHistoryAccessService access,
                                          PatientMedicalHistoryService history) {
        this.access = access;
        this.history = history;
    }

    @GetMapping("/patient-history-grants")
    public List<SharedPatientResponse> listSharedPatients(Authentication auth) {
        return access.listForDoctor((Long) auth.getPrincipal());
    }

    @GetMapping("/patients/{patientId}/medical-history")
    public HistoryResponse getSharedHistory(@PathVariable Long patientId, Authentication auth) {
        return history.forSharedPatient(patientId, auth);
    }
}
