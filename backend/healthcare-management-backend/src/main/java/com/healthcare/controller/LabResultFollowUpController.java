package com.healthcare.controller;

import com.healthcare.service.LabResultFollowUpService;
import com.healthcare.service.LabResultFollowUpService.DoctorQueueItem;
import com.healthcare.service.LabResultFollowUpService.FollowUpRequestResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class LabResultFollowUpController {
    private final LabResultFollowUpService followUps;

    public LabResultFollowUpController(LabResultFollowUpService followUps) {
        this.followUps = followUps;
    }

    public record FollowUpRequest(@Size(max = 1000) String message) { }
    public record FollowUpResponseRequest(@NotBlank @Size(max = 2000) String response) { }

    @PostMapping("/appointments/{appointmentId}/lab-orders/{orderId}/follow-up-requests")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public FollowUpRequestResponse request(@PathVariable Long appointmentId, @PathVariable Long orderId,
                                           @Valid @RequestBody FollowUpRequest request,
                                           Authentication auth) {
        return followUps.request(appointmentId, orderId, request.message(), auth);
    }

    @GetMapping("/doctor/lab-result-follow-up-queue")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DoctorQueueItem> doctorQueue(Authentication auth) {
        return followUps.doctorQueue(auth);
    }

    @PutMapping("/doctor/lab-result-follow-up-requests/{requestId}/respond")
    @PreAuthorize("hasRole('DOCTOR')")
    public FollowUpRequestResponse respond(@PathVariable Long requestId,
                                           @Valid @RequestBody FollowUpResponseRequest request,
                                           Authentication auth) {
        return followUps.respond(requestId, request.response(), auth);
    }
}
