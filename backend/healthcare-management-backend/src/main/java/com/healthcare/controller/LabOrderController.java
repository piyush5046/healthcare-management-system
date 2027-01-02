package com.healthcare.controller;

import com.healthcare.service.LabOrderService;
import com.healthcare.service.LabOrderService.LabResultReviewResponse;
import com.healthcare.service.LabOrderService.LabOrderResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/appointments/{appointmentId}/lab-orders")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class LabOrderController {
    private final LabOrderService labOrders;

    public LabOrderController(LabOrderService labOrders) {
        this.labOrders = labOrders;
    }

    public record LabOrderRequest(@NotBlank @Size(max = 200) String testName,
                                  @Size(max = 1000) String instructions) { }

    public record LabResultRequest(@NotBlank @Size(max = 10000) String result) { }

    @GetMapping
    @Transactional
    public List<LabOrderResponse> list(@PathVariable Long appointmentId, Authentication auth) {
        return labOrders.list(appointmentId, auth);
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public LabOrderResponse create(@PathVariable Long appointmentId,
                                   @Valid @RequestBody LabOrderRequest request,
                                   Authentication auth) {
        return labOrders.create(appointmentId, request.testName(), request.instructions(), auth);
    }

    @PutMapping("/{orderId}/result")
    @PreAuthorize("hasRole('DOCTOR')")
    public LabOrderResponse publishResult(@PathVariable Long appointmentId, @PathVariable Long orderId,
                                          @Valid @RequestBody LabResultRequest request,
                                          Authentication auth) {
        return labOrders.publishResult(appointmentId, orderId, request.result(), auth);
    }

    @PutMapping("/{orderId}/review")
    @PreAuthorize("hasRole('PATIENT')")
    public LabResultReviewResponse markResultReviewed(@PathVariable Long appointmentId,
                                                       @PathVariable Long orderId,
                                                       Authentication auth) {
        return labOrders.markResultReviewed(appointmentId, orderId, auth);
    }
}
