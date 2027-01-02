package com.healthcare.controller;

import com.healthcare.entity.Referral.Status;
import com.healthcare.service.ReferralService;
import com.healthcare.service.ReferralService.ReferralResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Future;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class ReferralController {
    private final ReferralService referrals;

    public ReferralController(ReferralService referrals) {
        this.referrals = referrals;
    }

    public record CreateReferralRequest(@NotNull Long receivingDoctorId,
                                        @NotBlank @Size(max = 1000) String reason) { }
    public record ReferralStatusRequest(@NotNull Status status, @Future Instant scheduledAt,
                                        @Size(max = 2000) String outcomeSummary) { }

    @GetMapping("/appointments/{appointmentId}/referrals")
    public List<ReferralResponse> forAppointment(@PathVariable Long appointmentId, Authentication auth) {
        return referrals.forAppointment(appointmentId, auth);
    }

    @PostMapping("/appointments/{appointmentId}/referrals")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferralResponse create(@PathVariable Long appointmentId,
                                   @Valid @RequestBody CreateReferralRequest request,
                                   Authentication auth) {
        return referrals.create(appointmentId, request.receivingDoctorId(), request.reason(), auth);
    }

    @GetMapping("/patient/referrals")
    @PreAuthorize("hasRole('PATIENT')")
    public List<ReferralResponse> patientReferrals(Authentication auth) {
        return referrals.patientReferrals(auth);
    }

    @GetMapping("/doctor/referral-queue")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<ReferralResponse> doctorQueue(Authentication auth) {
        return referrals.doctorQueue(auth);
    }

    @GetMapping("/doctor/referral-outbox")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<ReferralResponse> doctorOutbox(Authentication auth) {
        return referrals.doctorOutbox(auth);
    }

    @PatchMapping("/doctor/referrals/{referralId}/status")
    @PreAuthorize("hasRole('DOCTOR')")
    public ReferralResponse transition(@PathVariable Long referralId,
                                       @Valid @RequestBody ReferralStatusRequest request,
                                       Authentication auth) {
        return referrals.transition(referralId, request.status(), request.scheduledAt(),
                request.outcomeSummary(), auth);
    }
}
