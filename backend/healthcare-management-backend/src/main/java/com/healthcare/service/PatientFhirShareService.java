package com.healthcare.service;

import com.healthcare.entity.PatientFhirShare;
import com.healthcare.entity.PatientFhirShareAccessSession;
import com.healthcare.entity.PatientFhirShareAccessEvent;
import com.healthcare.repository.PatientFhirShareAccessSessionRepository;
import com.healthcare.repository.PatientFhirShareAccessEventRepository;
import com.healthcare.repository.PatientFhirShareRepository;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.PatientTimelineService.Category;
import com.healthcare.service.PatientTimelineService.FhirBundle;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PatientFhirShareService {
    private static final int MAX_EXPIRY_DAYS = 30;
    private static final int MAX_CATEGORIES = Category.values().length;
    private static final int MAX_VERIFICATION_SENDS = 5;
    private static final int MAX_VERIFICATION_ATTEMPTS = 5;
    private static final Duration VERIFICATION_CODE_LIFETIME = Duration.ofMinutes(10);
    private static final Duration VERIFICATION_SEND_COOLDOWN = Duration.ofMinutes(1);
    private static final Duration ACCESS_SESSION_LIFETIME = Duration.ofMinutes(15);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record CreateRequest(List<Category> categories, LocalDate fromDate, LocalDate throughDate,
                                Integer durationDays, String recipientEmail) { }
    public record ShareResponse(Long id, String token, List<Category> categories,
                                LocalDate fromDate, LocalDate throughDate,
                                Instant createdAt, Instant expiresAt, Instant revokedAt, String status,
                                String recipientEmail, long accessCount, List<Instant> recentAccesses) { }
    public record VerificationChallenge(boolean sent, Instant codeExpiresAt, Instant resendAvailableAt) { }
    public record VerifiedAccessSession(String sessionToken, Instant expiresAt) { }

    private final PatientFhirShareRepository shares;
    private final PatientFhirShareAccessSessionRepository sessions;
    private final PatientFhirShareAccessEventRepository accessEvents;
    private final UserAccountRepository users;
    private final PatientTimelineService timeline;
    private final AuditService audit;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;

    public PatientFhirShareService(PatientFhirShareRepository shares,
                                   PatientFhirShareAccessSessionRepository sessions,
                                   PatientFhirShareAccessEventRepository accessEvents,
                                   UserAccountRepository users, PatientTimelineService timeline,
                                   AuditService audit, PasswordEncoder passwords,
                                   ApplicationEventPublisher events) {
        this.shares = shares;
        this.sessions = sessions;
        this.accessEvents = accessEvents;
        this.users = users;
        this.timeline = timeline;
        this.audit = audit;
        this.passwords = passwords;
        this.events = events;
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
    public VerificationChallenge requestVerification(String shareToken) {
        PatientFhirShare share = findActiveShare(shareToken, Instant.now());
        Instant now = Instant.now();
        Instant resendAvailableAt = share.getVerificationCodeSentAt() == null
                ? now : share.getVerificationCodeSentAt().plus(VERIFICATION_SEND_COOLDOWN);
        if (resendAvailableAt.isAfter(now)) {
            return new VerificationChallenge(false, share.getVerificationCodeExpiresAt(), resendAvailableAt);
        }
        if (share.getVerificationSendCount() >= MAX_VERIFICATION_SENDS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "The verification email limit was reached. Ask the patient to create a new share.");
        }

        String code = newVerificationCode();
        Instant expiresAt = now.plus(VERIFICATION_CODE_LIFETIME);
        share.setVerificationCode(passwords.encode(code), expiresAt, now);
        shares.saveAndFlush(share);
        events.publishEvent(new FhirShareVerificationEmailRequested(
                share.getRecipientEmail(), code, expiresAt));
        return new VerificationChallenge(true, expiresAt, now.plus(VERIFICATION_SEND_COOLDOWN));
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public VerifiedAccessSession verifyRecipient(String shareToken, String code) {
        Instant now = Instant.now();
        PatientFhirShare share = findActiveShare(shareToken, now);
        if (code == null || !code.matches("\\d{6}")
                || share.getVerificationCodeHash() == null
                || share.getVerificationCodeExpiresAt() == null
                || !share.getVerificationCodeExpiresAt().isAfter(now)) {
            throw invalidVerificationCode();
        }
        if (share.getVerificationAttemptCount() >= MAX_VERIFICATION_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many verification attempts. Request a new code.");
        }
        if (!passwords.matches(code, share.getVerificationCodeHash())) {
            share.recordVerificationFailure();
            shares.saveAndFlush(share);
            throw invalidVerificationCode();
        }

        share.consumeVerificationCode();
        shares.saveAndFlush(share);
        String sessionToken = newToken();
        Instant expiresAt = now.plus(ACCESS_SESSION_LIFETIME);
        sessions.saveAndFlush(new PatientFhirShareAccessSession(share, hashToken(sessionToken), now, expiresAt));
        return new VerifiedAccessSession(sessionToken, expiresAt);
    }

    @Transactional
    public FhirBundle access(String sessionToken) {
        if (sessionToken == null || sessionToken.length() != 43) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Instant now = Instant.now();
        PatientFhirShareAccessSession session = sessions
                .findByTokenHashAndExpiresAtAfter(hashToken(sessionToken), now)
                .filter(accessSession -> accessSession.getShare().getRevokedAt() == null
                        && accessSession.getShare().getExpiresAt().isAfter(now))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        PatientFhirShare share = session.getShare();
        accessEvents.saveAndFlush(new PatientFhirShareAccessEvent(share, now));
        return timeline.exportFhirBundleForShare(share.getPatient().getId(),
                Set.copyOf(parseCategories(share.getCategories())), share.getFromDate(), share.getThroughDate());
    }

    @Scheduled(fixedDelayString = "${app.fhir-share.cleanup-interval-ms:3600000}")
    @Transactional
    public void deleteExpiredAccessSessions() {
        sessions.deleteExpired(Instant.now());
    }

    private PatientFhirShare findActiveShare(String token, Instant now) {
        if (token == null || token.length() != 43) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return shares.findActiveForUpdate(hashToken(token), now)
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

    private static String newVerificationCode() {
        return String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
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

    private static ResponseStatusException invalidVerificationCode() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "The verification code is invalid or expired");
    }
}
