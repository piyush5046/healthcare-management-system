package com.healthcare.controller;

import com.healthcare.service.DoctorReviewService;
import com.healthcare.service.DoctorReviewService.ReviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/appointments/{appointmentId}/review")
@PreAuthorize("hasRole('PATIENT')")
public class AppointmentReviewController {
    private final DoctorReviewService reviews;

    public AppointmentReviewController(DoctorReviewService reviews) {
        this.reviews = reviews;
    }

    public record ReviewRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 1000) String comment) { }

    @GetMapping
    public ResponseEntity<ReviewResponse> ownReview(@PathVariable Long appointmentId, Authentication auth) {
        return reviews.ownReview(appointmentId, auth)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse submit(@PathVariable Long appointmentId, @Valid @RequestBody ReviewRequest request,
                                 Authentication auth) {
        return reviews.submit(appointmentId, request.rating(), request.comment(), auth);
    }
}
