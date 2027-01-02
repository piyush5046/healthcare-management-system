package com.healthcare.controller;

import com.healthcare.service.PatientFhirShareService;
import com.healthcare.service.PatientTimelineService.FhirBundle;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/external/fhir-shares")
public class ExternalFhirShareController {
    private final PatientFhirShareService shares;

    public ExternalFhirShareController(PatientFhirShareService shares) {
        this.shares = shares;
    }

    @PostMapping("/access")
    public ResponseEntity<FhirBundle> access(@RequestHeader("X-FHIR-Share-Token") String token) {
        return ResponseEntity.status(HttpStatus.OK)
                .contentType(MediaType.valueOf("application/fhir+json"))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(shares.access(token));
    }
}
