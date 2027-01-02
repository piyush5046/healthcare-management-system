package com.healthcare.controller;

import com.healthcare.entity.PrescriptionRefillRequest.Status;
import com.healthcare.service.PrescriptionRefillService;
import com.healthcare.service.PrescriptionRefillService.DoctorRefillRequest;
import com.healthcare.service.PrescriptionRefillService.PatientPrescription;
import com.healthcare.service.PrescriptionRefillService.RefillRequestResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class PrescriptionRefillController {
    private final PrescriptionRefillService refills;

    public PrescriptionRefillController(PrescriptionRefillService refills) {
        this.refills = refills;
    }

    public record PatientRequest(@Size(max = 500) String note) { }
    public record ReviewRequest(@NotNull Status status, @Size(max = 500) String note) { }

    @GetMapping("/patient/medications")
    @PreAuthorize("hasRole('PATIENT')")
    public List<PatientPrescription> patientPrescriptions(Authentication auth) {
        return refills.patientPrescriptions(auth);
    }

    @PostMapping("/patient/prescriptions/{prescriptionId}/refill-requests")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public RefillRequestResponse requestRefill(@PathVariable Long prescriptionId,
                                              @Valid @RequestBody PatientRequest request,
                                              Authentication auth) {
        return refills.requestRefill(prescriptionId, request.note(), auth);
    }

    @GetMapping("/doctor/refill-requests")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DoctorRefillRequest> doctorQueue(Authentication auth) {
        return refills.doctorQueue(auth);
    }

    @PatchMapping("/doctor/refill-requests/{requestId}")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional
    public RefillRequestResponse review(@PathVariable Long requestId,
                                        @Valid @RequestBody ReviewRequest request,
                                        Authentication auth) {
        return refills.review(requestId, request.status(), request.note(), auth);
    }
}
