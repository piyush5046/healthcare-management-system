package com.healthcare.controller;

import com.healthcare.service.PatientFhirShareService;
import com.healthcare.service.PatientFhirShareService.CreateRequest;
import com.healthcare.service.PatientFhirShareService.ShareResponse;
import com.healthcare.service.PatientTimelineService.Category;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/patients/me/fhir-shares")
@PreAuthorize("hasRole('PATIENT')")
public class PatientFhirShareController {
    public record CreateShareRequest(@NotEmpty @Size(max = 7) List<@NotNull Category> categories,
                                     LocalDate fromDate, LocalDate throughDate,
                                     @NotNull @Min(1) @Max(30) Integer durationDays,
                                     @NotNull @NotEmpty @Email @Size(max = 254) String recipientEmail) { }

    private final PatientFhirShareService shares;

    public PatientFhirShareController(PatientFhirShareService shares) {
        this.shares = shares;
    }

    @GetMapping
    public List<ShareResponse> list(Authentication auth) {
        return shares.listForPatient((Long) auth.getPrincipal());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShareResponse create(@Valid @RequestBody CreateShareRequest request, Authentication auth) {
        return shares.create((Long) auth.getPrincipal(), new CreateRequest(
                request.categories(), request.fromDate(), request.throughDate(),
                request.durationDays(), request.recipientEmail()));
    }

    @DeleteMapping("/{shareId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable Long shareId, Authentication auth) {
        shares.revoke((Long) auth.getPrincipal(), shareId);
    }
}
