package com.healthcare.controller;

import com.healthcare.service.NotificationPreferenceService;
import com.healthcare.service.NotificationPreferenceService.Preferences;
import com.healthcare.service.NotificationPreferenceService.UpdateRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notification-preferences")
public class NotificationPreferenceController {
    private final NotificationPreferenceService preferences;

    public NotificationPreferenceController(NotificationPreferenceService preferences) {
        this.preferences = preferences;
    }

    @GetMapping
    public Preferences get(Authentication auth) {
        return preferences.get((Long) auth.getPrincipal());
    }

    @PutMapping
    public Preferences update(@Valid @RequestBody UpdateRequest request, Authentication auth) {
        return preferences.update((Long) auth.getPrincipal(), request);
    }
}
