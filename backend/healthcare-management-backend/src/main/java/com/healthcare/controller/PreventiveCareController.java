package com.healthcare.controller;

import com.healthcare.entity.PreventiveCareItem;
import com.healthcare.service.PreventiveCareService;
import com.healthcare.service.PreventiveCareService.PreventiveCareResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
public class PreventiveCareController {
    private final PreventiveCareService care;

    public PreventiveCareController(PreventiveCareService care) {
        this.care = care;
    }

    public record CreateRequest(@NotNull PreventiveCareItem.Category category,
                                @NotBlank @Size(max = 200) String title,
                                @NotNull LocalDate dueDate) { }
    public record StatusRequest(@NotNull PreventiveCareItem.Status status) { }

    @GetMapping("/appointments/{appointmentId}/preventive-care")
    public List<PreventiveCareResponse> forAppointment(@PathVariable Long appointmentId, Authentication auth) {
        return care.forAppointment(appointmentId, auth);
    }

    @PostMapping("/appointments/{appointmentId}/preventive-care")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public PreventiveCareResponse create(@PathVariable Long appointmentId,
                                         @Valid @RequestBody CreateRequest request,
                                         Authentication auth) {
        return care.create(appointmentId, request.category(), request.title(), request.dueDate(), auth);
    }

    @GetMapping("/patient/preventive-care")
    @PreAuthorize("hasRole('PATIENT')")
    public List<PreventiveCareResponse> forPatient(Authentication auth) {
        return care.forPatient(auth);
    }

    @PatchMapping("/patient/preventive-care/{itemId}/status")
    @PreAuthorize("hasRole('PATIENT')")
    public PreventiveCareResponse changeStatus(@PathVariable Long itemId,
                                                @Valid @RequestBody StatusRequest request,
                                                Authentication auth) {
        return care.changeStatus(itemId, request.status(), auth);
    }
}
