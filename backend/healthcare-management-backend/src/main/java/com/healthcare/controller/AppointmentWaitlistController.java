package com.healthcare.controller;

import com.healthcare.service.AppointmentWaitlistService;
import com.healthcare.service.AppointmentWaitlistService.EntryResponse;
import com.healthcare.service.AppointmentWaitlistService.ClaimResponse;
import com.healthcare.service.AppointmentWaitlistService.JoinRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/waitlist")
@PreAuthorize("hasRole('PATIENT')")
public class AppointmentWaitlistController {
    private final AppointmentWaitlistService waitlist;

    public AppointmentWaitlistController(AppointmentWaitlistService waitlist) {
        this.waitlist = waitlist;
    }

    @GetMapping
    public List<EntryResponse> list(Authentication auth) {
        return waitlist.list((Long) auth.getPrincipal());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntryResponse join(@Valid @RequestBody JoinRequest request, Authentication auth) {
        return waitlist.join((Long) auth.getPrincipal(), request);
    }

    @DeleteMapping("/{id}")
    public EntryResponse withdraw(@PathVariable Long id, Authentication auth) {
        return waitlist.withdraw((Long) auth.getPrincipal(), id);
    }

    @PostMapping("/{id}/accept")
    public ClaimResponse accept(@PathVariable Long id, Authentication auth) {
        return waitlist.accept((Long) auth.getPrincipal(), id);
    }
}
