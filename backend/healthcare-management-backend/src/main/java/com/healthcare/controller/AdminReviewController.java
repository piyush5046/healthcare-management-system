package com.healthcare.controller;

import com.healthcare.service.DoctorReviewService;
import com.healthcare.service.DoctorReviewService.ModerationResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/reviews")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReviewController {
    private final DoctorReviewService reviews;

    public AdminReviewController(DoctorReviewService reviews) {
        this.reviews = reviews;
    }

    public record VisibilityRequest(@NotNull Boolean hidden) { }

    @GetMapping
    public List<ModerationResponse> list() {
        return reviews.listForModeration();
    }

    @PatchMapping("/{id}/visibility")
    public ModerationResponse updateVisibility(@PathVariable Long id, @Valid @RequestBody VisibilityRequest request,
                                               Authentication auth) {
        return reviews.setHidden(id, request.hidden(), auth);
    }
}
