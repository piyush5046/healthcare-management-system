package com.healthcare.service;

import com.healthcare.entity.PatientFhirShare;
import com.healthcare.entity.PatientFhirShareAccessEvent;
import com.healthcare.entity.Notification;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.PatientFhirShareAccessEventRepository;
import com.healthcare.repository.PatientFhirShareRepository;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.PatientTimelineService.Category;
import com.healthcare.service.PatientTimelineService.FhirBundle;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PatientFhirShareService {
    private static final int MAX_EXPIRY_DAYS = 30;
    private static final int MAX_CATEGORIES = Category.values().length;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record CreateRequest(List<Category> categories, LocalDate fromDate, LocalDate throughDate,
                                Integer durationDays, String recipientEmail) { }
    public record ShareResponse(Long id, String token, List<Category> categories,
                                LocalDate fromDate, LocalDate throughDate,
                                Instant createdAt, Instant expiresAt, Instant revokedAt, String status,
                                String recipientEmail, long accessCount, List<Instant> recentAccesses) { }

    private final PatientFhirShareRepository shares;
    private final PatientFhirShareAccessEventRepository accessEvents;
    private final UserAccountRepository users;
    private final PatientTimelineService timeline;
    private final AuditService audit;
    private final NotificationService notifications;

    public PatientFhirShareService(PatientFhirShareRepository shares,
                                   PatientFhirShareAccessEventRepository accessEvents,
                                   UserAccountRepository users, PatientTimelineService timeline,
                                   AuditService audit, NotificationService notifications) {
        this.shares = shares;
        this.accessEvents = accessEvents;
        this.users = users;
        this.timeline = timeline;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public ShareResponse create(Long patientId, CreateRequest request) {
        String recipientEmail = normalizeEmail(request.recipientEmail());
        if (recipientEmail.isBlank() || recipientEmail.length() > 254
                || !recipientEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid recipient email address");
        }
        if (request.categories() == null || request.categories().isEmpty()
                || request.categories().size() > MAX_CATEGORIES
                || request.categories().stream().anyMatch(category -> category == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select one or more record categories");
        }
        if (request.durationDays() == null || request.durationDays() < 1
                || request.durationDays() > MAX_EXPIRY_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Share duration must be between 1 and 30 days");
        }
        if (request.fromDate() != null && request.throughDate() != null
                && request.fromDate().isAfter(request.throughDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The start date must be on or before the end date");
        }

        List<Category> categories = request.categories().stream().distinct().sorted().toList();
        String categoryScope = categories.stream().map(Enum::name).collect(Collectors.joining(","));
        String token = newToken();
        Instant now = Instant.now();
        var patient = users.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        PatientFhirShare share = shares.saveAndFlush(new PatientFhirShare(patient, hashToken(token),
                categoryScope, recipientEmail, request.fromDate(), request.throughDate(), now,
                now.plus(request.durationDays(), ChronoUnit.DAYS)));
        audit.record(patientId, "FHIR_SHARE_CREATED", "PATIENT_FHIR_SHARE", share.getId());
        return response(share, token, now);
    }

    @Transactional(readOnly = true)
    public List<ShareResponse> listForPatient(Long patientId) {
        Instant now = Instant.now();
        return shares.findByPatient_IdOrderByCreatedAtDescIdDesc(patientId).stream()
                .map(share -> response(share, null, now))
                .toList();
    }

    @Transactional
    public void revoke(Long patientId, Long shareId) {
        PatientFhirShare share = shares.findByIdAndPatient_Id(shareId, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (share.getRevokedAt() == null) {
            share.revoke(Instant.now());
            shares.saveAndFlush(share);
            audit.record(patientId, "FHIR_SHARE_REVOKED", "PATIENT_FHIR_SHARE", share.getId());
        }
    }

    @Transactional
    public FhirBundle access(String shareToken, Long doctorId) {
        Instant now = Instant.now();
        PatientFhirShare share = findActiveShare(shareToken, now);
        var doctor = users.findById(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!UserAccount.Role.DOCTOR.name().equals(doctor.getRole()) || !doctor.isEmailVerified()
                || !doctor.getEmail().equals(share.getRecipientEmail())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This share is restricted to the email-verified doctor selected by the patient");
        }
        accessEvents.saveAndFlush(new PatientFhirShareAccessEvent(share, now));
        notifications.send(share.getPatient().getId(), Notification.Type.FHIR_SHARE_ACCESSED, share.getId());
        return timeline.exportFhirBundleForShare(share.getPatient().getId(),
                Set.copyOf(parseCategories(share.getCategories())), share.getFromDate(), share.getThroughDate());
    }

    private PatientFhirShare findActiveShare(String token, Instant now) {
        if (token == null || token.length() != 43) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return shares.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hashToken(token), now)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private ShareResponse response(PatientFhirShare share, String token, Instant now) {
        String status = share.getRevokedAt() != null ? "REVOKED"
                : share.getExpiresAt().isAfter(now) ? "ACTIVE" : "EXPIRED";
        List<Instant> recentAccesses = accessEvents.findTop20ByShare_IdOrderByAccessedAtDesc(share.getId())
                .stream().map(PatientFhirShareAccessEvent::getAccessedAt).toList();
        return new ShareResponse(share.getId(), token, parseCategories(share.getCategories()),
                share.getFromDate(), share.getThroughDate(), share.getCreatedAt(), share.getExpiresAt(),
                share.getRevokedAt(), status, share.getRecipientEmail(),
                accessEvents.countByShare_Id(share.getId()), recentAccesses);
    }

    private static List<Category> parseCategories(String categories) {
        return Stream.of(categories.split(",")).map(Category::valueOf).toList();
    }

    private static String newToken() {
        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required to secure FHIR share tokens", exception);
        }
    }

}
