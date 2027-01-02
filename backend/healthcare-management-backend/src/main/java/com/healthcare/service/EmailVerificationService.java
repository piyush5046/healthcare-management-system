package com.healthcare.service;

import com.healthcare.entity.EmailVerificationToken;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.EmailVerificationTokenRepository;
import com.healthcare.repository.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class EmailVerificationService {
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(24);
    private static final Duration REQUEST_COOLDOWN = Duration.ofMinutes(1);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailVerificationTokenRepository verificationTokens;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final String frontendUrl;

    public EmailVerificationService(EmailVerificationTokenRepository verificationTokens, UserAccountRepository users,
                                    ApplicationEventPublisher events, AuditService audit,
                                    @Value("${app.frontend-url}") String frontendUrl) {
        this.verificationTokens = verificationTokens;
        this.users = users;
        this.events = events;
        this.audit = audit;
        this.frontendUrl = frontendUrl;
    }

    @Transactional
    public void request(String email) {
        Instant now = Instant.now();
        verificationTokens.deleteExpired(now);
        users.findByEmail(AccountService.normalize(email))
                .filter(user -> user.isAccountActive() && !user.isEmailVerified())
                .ifPresent(user -> {
                    if (verificationTokens.latestCreatedAtForUser(user.getId())
                            .filter(createdAt -> createdAt.plus(REQUEST_COOLDOWN).isAfter(now)).isPresent()) {
                        return;
                    }
                    verificationTokens.deleteAllForUser(user.getId());
                    String token = newToken();
                    verificationTokens.saveAndFlush(new EmailVerificationToken(
                            hash(token), user, now, now.plus(TOKEN_LIFETIME)));
                    String link = UriComponentsBuilder.fromUriString(frontendUrl)
                            .pathSegment("login")
                            .queryParam("emailVerificationToken", token)
                            .build()
                            .encode()
                            .toUriString();
                    events.publishEvent(new EmailVerificationEmailRequested(user.getEmail(), link));
                    audit.record(user.getId(), "EMAIL_VERIFICATION_REQUESTED", "ACCOUNT", user.getId());
                });
    }

    @Transactional
    public void verify(String token) {
        String tokenHash = hash(token);
        EmailVerificationToken verification = verificationTokens.findById(tokenHash)
                .orElseThrow(EmailVerificationService::invalidToken);
        Instant now = Instant.now();
        if (!verification.getExpiresAt().isAfter(now) || verificationTokens.consumeValid(tokenHash, now) != 1) {
            throw invalidToken();
        }
        Long userId = verification.getUser().getId();
        if (users.markEmailVerified(userId) != 1) {
            throw invalidToken();
        }
        verificationTokens.deleteAllForUser(userId);
        audit.record(userId, "EMAIL_VERIFIED", "ACCOUNT", userId);
    }

    @Scheduled(fixedDelayString = "${app.email-verification.cleanup-interval-ms:3600000}")
    @Transactional
    public void deleteExpiredTokens() {
        verificationTokens.deleteExpired(Instant.now());
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static ResponseStatusException invalidToken() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email verification link is invalid or expired");
    }
}
