package com.healthcare.controller;

import com.healthcare.entity.Doctor;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.DoctorReviewRepository;
import com.healthcare.service.DoctorInvitationService;
import com.healthcare.service.DoctorInvitationService.InvitationResponse;
import com.healthcare.service.AvailabilityService;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/doctors")
public class DoctorController {
    private final DoctorRepository doctors;
    private final DoctorInvitationService invitations;
    private final AvailabilityService availability;
    private final DoctorReviewRepository reviews;

    public DoctorController(DoctorRepository doctors, DoctorInvitationService invitations,
                            AvailabilityService availability, DoctorReviewRepository reviews) {
        this.doctors = doctors;
        this.invitations = invitations;
        this.availability = availability;
        this.reviews = reviews;
    }

    public record CreateDoctor(@NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 120) String name,
                               @NotBlank @Size(max = 120) String specialization) { }
    public record DoctorResponse(Long id, String name, String specialization, String timezone,
                                 double averageRating, long reviewCount) {
        static DoctorResponse from(Doctor doctor, double averageRating, long reviewCount) {
            return new DoctorResponse(doctor.getId(), doctor.getName(), doctor.getSpecialization(), doctor.getTimezone(),
                    averageRating, reviewCount);
        }
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public DoctorResponse create(@Valid @RequestBody CreateDoctor request, Authentication auth) {
        Doctor doctor = invitations.create(request.email(), request.name(), request.specialization(),
                (Long) auth.getPrincipal());
        return DoctorResponse.from(doctor, 0, 0);
    }

    @GetMapping("/invitations")
    @PreAuthorize("hasRole('ADMIN')")
    public List<InvitationResponse> invitationList() {
        return invitations.list();
    }

    @PostMapping("/invitations/{doctorId}/resend")
    @PreAuthorize("hasRole('ADMIN')")
    public InvitationResponse resendInvitation(@PathVariable Long doctorId, Authentication auth) {
        return invitations.resend(doctorId, (Long) auth.getPrincipal());
    }

    @DeleteMapping("/invitations/{doctorId}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(@PathVariable Long doctorId, Authentication auth) {
        invitations.revoke(doctorId, (Long) auth.getPrincipal());
    }

    @GetMapping
    public List<DoctorResponse> list() {
        Map<Long, DoctorReviewRepository.DoctorRatingSummary> summaries = reviews.summarizeByDoctor().stream()
                .collect(Collectors.toMap(DoctorReviewRepository.DoctorRatingSummary::getDoctorId, summary -> summary));
        return doctors.findByUser_AccountActiveTrue().stream().map(doctor -> {
            DoctorReviewRepository.DoctorRatingSummary summary = summaries.get(doctor.getId());
            return DoctorResponse.from(doctor, summary == null ? 0 : summary.getAverageRating(),
                    summary == null ? 0 : summary.getReviewCount());
        }).toList();
    }

    @GetMapping("/me/availability")
    @PreAuthorize("hasRole('DOCTOR')")
    public AvailabilityService.Schedule ownAvailability(Authentication auth) {
        return availability.ownSchedule((Long) auth.getPrincipal());
    }

    @PutMapping("/me/availability")
    @PreAuthorize("hasRole('DOCTOR')")
    public AvailabilityService.Schedule updateAvailability(@Valid @RequestBody AvailabilityService.Schedule schedule,
                                                            Authentication auth) {
        return availability.replace((Long) auth.getPrincipal(), schedule);
    }

    @GetMapping("/me/time-off")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<AvailabilityService.TimeOffResponse> timeOff(Authentication auth) {
        return availability.ownTimeOff((Long) auth.getPrincipal());
    }

    @PostMapping("/me/time-off")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public AvailabilityService.TimeOffResponse addTimeOff(@Valid @RequestBody AvailabilityService.ConfirmTimeOff request,
                                                           Authentication auth) {
        return availability.addTimeOff((Long) auth.getPrincipal(), request);
    }

    @PostMapping("/me/time-off/preview")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<AvailabilityService.Conflict> previewTimeOff(@Valid @RequestBody AvailabilityService.TimeOffRequest request,
                                                              Authentication auth) {
        return availability.previewTimeOff((Long) auth.getPrincipal(), request);
    }

    @DeleteMapping("/me/time-off/{id}")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeTimeOff(@PathVariable Long id, Authentication auth) {
        availability.removeTimeOff((Long) auth.getPrincipal(), id);
    }

    @GetMapping("/{id}/slots")
    public List<Instant> slots(@PathVariable Long id, @RequestParam(required = false) String date) {
        try {
            if (date == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date is required");
            return availability.availableSlots(id, LocalDate.parse(date));
        } catch (DateTimeException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date", error);
        }
    }

    @GetMapping("/{id}/waitlist-slots")
    @PreAuthorize("hasRole('PATIENT')")
    public List<Instant> waitlistSlots(@PathVariable Long id, @RequestParam(required = false) String date) {
        try {
            if (date == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date is required");
            return availability.waitlistSlots(id, LocalDate.parse(date));
        } catch (DateTimeException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date", error);
        }
    }
}
