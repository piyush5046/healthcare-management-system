package com.healthcare.controller;

import com.healthcare.entity.PatientProfile;
import com.healthcare.repository.PatientProfileRepository;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/patients/me")
@PreAuthorize("hasRole('PATIENT')")
public class PatientProfileController {
    private final PatientProfileRepository profiles;
    private final UserAccountRepository users;
    private final AuditService audit;

    public PatientProfileController(PatientProfileRepository profiles, UserAccountRepository users, AuditService audit) {
        this.profiles = profiles;
        this.users = users;
        this.audit = audit;
    }

    public record ProfileRequest(@NotBlank @Size(max = 120) String name, @Size(max = 30) String phone) { }
    public record ProfileResponse(Long id, String name, String phone) {
        static ProfileResponse from(PatientProfile profile) {
            return new ProfileResponse(profile.getId(), profile.getName(), profile.getPhone());
        }
    }

    @GetMapping
    public ProfileResponse get(Authentication auth) {
        Long id = (Long) auth.getPrincipal();
        PatientProfile profile = profiles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        audit.record(id, "PROFILE_READ", "PATIENT", id);
        return ProfileResponse.from(profile);
    }

    @PutMapping
    @Transactional
    public ProfileResponse update(@Valid @RequestBody ProfileRequest request, Authentication auth) {
        Long id = (Long) auth.getPrincipal();
        PatientProfile profile = profiles.findById(id).orElseGet(() -> new PatientProfile(
                users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED))));
        profile.update(request.name().trim(), request.phone());
        profiles.saveAndFlush(profile);
        audit.record(id, "PROFILE_UPDATED", "PATIENT", id);
        return ProfileResponse.from(profile);
    }
}
