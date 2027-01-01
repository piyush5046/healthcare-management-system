package com.healthcare.controller;

import com.healthcare.service.DoctorReviewService;
import com.healthcare.service.DoctorReviewService.DoctorReviewResponse;
import com.healthcare.service.DoctorReviewService.ReviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DoctorReviewController {
    private final DoctorReviewService reviews;

    public DoctorReviewController(DoctorReviewService reviews) {
        this.reviews = reviews;
    }

    public record ResponseRequest(@NotBlank @Size(max = 1000) String response) { }

    @GetMapping("/doctors/{doctorId}/reviews")
    public List<ReviewResponse> publicReviews(@PathVariable Long doctorId) {
        return reviews.listPublicForDoctor(doctorId);
    }

    @GetMapping("/doctor/reviews")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<DoctorReviewResponse> ownReviews(Authentication auth) {
        return reviews.listForDoctor((Long) auth.getPrincipal());
    }

    @PutMapping("/doctor/reviews/{reviewId}/response")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorReviewResponse respond(@PathVariable Long reviewId, @Valid @RequestBody ResponseRequest request,
                                        Authentication auth) {
        return reviews.respond(reviewId, request.response(), auth);
    }

    @DeleteMapping("/doctor/reviews/{reviewId}/response")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeResponse(@PathVariable Long reviewId, Authentication auth) {
        reviews.removeResponse(reviewId, auth);
    }
}
