package com.healthcare.controller;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.AppointmentRescheduleRequest;
import com.healthcare.service.AppointmentActivityService;
import com.healthcare.service.AppointmentActivityService.ActivityResponse;
import com.healthcare.service.AppointmentService;
import com.healthcare.service.AppointmentService.AppointmentResponse;
import com.healthcare.service.AppointmentService.RescheduleHistoryResponse;
import com.healthcare.service.AppointmentService.RescheduleRequestResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/appointments")
public class AppointmentController {
    private final AppointmentService appointments;
    private final AppointmentActivityService activity;

    public AppointmentController(AppointmentService appointments, AppointmentActivityService activity) {
        this.appointments = appointments;
        this.activity = activity;
    }

    public record BookRequest(@NotNull Long doctorId, @NotNull Instant startsAt, Long referralId) { }
    public record RescheduleRequest(@NotNull Instant startsAt) { }
    public record StatusRequest(@NotNull Appointment.Status status) { }

    @PostMapping
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentResponse book(@Valid @RequestBody BookRequest request, Authentication auth) {
        return appointments.book((Long) auth.getPrincipal(), request.doctorId(), request.startsAt(),
                request.referralId());
    }

    @GetMapping
    public List<AppointmentResponse> list(Authentication auth) {
        return appointments.list(auth);
    }

    @GetMapping("/waiting-room")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<AppointmentResponse> waitingRoom(Authentication auth) {
        return appointments.waitingRoom((Long) auth.getPrincipal());
    }

    @PostMapping("/{id}/check-in")
    @PreAuthorize("hasRole('PATIENT')")
    public AppointmentResponse checkIn(@PathVariable Long id, Authentication auth) {
        return appointments.checkIn(id, (Long) auth.getPrincipal());
    }

    @GetMapping("/{id}/activity")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public List<ActivityResponse> activity(@PathVariable Long id, Authentication auth) {
        return activity.list(id, auth);
    }

    @PatchMapping("/{id}/reschedule")
    @PreAuthorize("hasRole('PATIENT')")
    public AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest request,
                                          Authentication auth) {
        return appointments.reschedule(id, (Long) auth.getPrincipal(), request.startsAt());
    }

    @GetMapping("/{id}/reschedule-history")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public List<RescheduleHistoryResponse> rescheduleHistory(@PathVariable Long id, Authentication auth) {
        return appointments.rescheduleHistory(id, auth);
    }

    @GetMapping("/{id}/reschedule-requests")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public List<RescheduleRequestResponse> rescheduleRequests(@PathVariable Long id, Authentication auth) {
        return appointments.rescheduleRequests(id, auth);
    }

    @PostMapping("/{id}/reschedule-requests")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public RescheduleRequestResponse requestReschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest request,
                                                        Authentication auth) {
        return appointments.requestReschedule(id, (Long) auth.getPrincipal(), request.startsAt());
    }

    @PostMapping("/{id}/reschedule-requests/{requestId}/accept")
    @PreAuthorize("hasRole('DOCTOR')")
    public RescheduleRequestResponse acceptRequest(@PathVariable Long id, @PathVariable Long requestId, Authentication auth) {
        return appointments.acceptRescheduleRequest(id, requestId, (Long) auth.getPrincipal());
    }

    @PostMapping("/{id}/reschedule-requests/{requestId}/decline")
    @PreAuthorize("hasRole('DOCTOR')")
    public RescheduleRequestResponse declineRequest(@PathVariable Long id, @PathVariable Long requestId, Authentication auth) {
        return appointments.resolveRescheduleRequest(id, requestId, auth, AppointmentRescheduleRequest.Status.DECLINED);
    }

    @PostMapping("/{id}/reschedule-requests/{requestId}/withdraw")
    @PreAuthorize("hasRole('PATIENT')")
    public RescheduleRequestResponse withdrawRequest(@PathVariable Long id, @PathVariable Long requestId, Authentication auth) {
        return appointments.resolveRescheduleRequest(id, requestId, auth, AppointmentRescheduleRequest.Status.WITHDRAWN);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public AppointmentResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request,
                                             Authentication auth) {
        return appointments.changeStatus(id, request.status(), auth);
    }
}
