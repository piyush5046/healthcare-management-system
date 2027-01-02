package com.healthcare.service;

import com.healthcare.entity.PasswordResetToken;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.PasswordResetTokenRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class PasswordResetService {
    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    private static final Duration REQUEST_COOLDOWN = Duration.ofMinutes(1);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasswordResetTokenRepository resetTokens;
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final RefreshTokenService refreshTokens;
    private final String frontendUrl;

    public PasswordResetService(PasswordResetTokenRepository resetTokens, UserAccountRepository users,
                                PasswordEncoder passwords, ApplicationEventPublisher events, AuditService audit,
                                RefreshTokenService refreshTokens,
                                @Value("${app.frontend-url}") String frontendUrl) {
        this.resetTokens = resetTokens;
        this.users = users;
        this.passwords = passwords;
        this.events = events;
        this.audit = audit;
        this.refreshTokens = refreshTokens;
        this.frontendUrl = frontendUrl;
    }

    @Transactional
    public void request(String email) {
        Instant now = Instant.now();
        resetTokens.deleteExpired(now);
        users.findByEmail(AccountService.normalize(email)).filter(UserAccount::isAccountActive).ifPresent(user -> {
            if (resetTokens.latestCreatedAtForUser(user.getId())
                    .filter(createdAt -> createdAt.plus(REQUEST_COOLDOWN).isAfter(now)).isPresent()) {
                return;
            }
            resetTokens.deleteAllForUser(user.getId());
            String token = newToken();
            resetTokens.saveAndFlush(new PasswordResetToken(
                    hash(token), user, now, now.plus(TOKEN_LIFETIME)));
            String link = UriComponentsBuilder.fromUriString(frontendUrl)
                    .pathSegment("login")
                    .queryParam("passwordResetToken", token)
                    .build()
                    .encode()
                    .toUriString();
            events.publishEvent(new PasswordResetEmailRequested(user.getEmail(), link));
            audit.record(user.getId(), "PASSWORD_RESET_REQUESTED", "ACCOUNT", user.getId());
        });
    }

    @Transactional
    public void reset(String token, String newPassword) {
        AccountService.validatePassword(newPassword);
        String tokenHash = hash(token);
        PasswordResetToken reset = resetTokens.findById(tokenHash)
                .orElseThrow(PasswordResetService::invalidToken);
        Instant now = Instant.now();
        if (!reset.getExpiresAt().isAfter(now) || resetTokens.consumeValid(tokenHash, now) != 1) {
            throw invalidToken();
        }
        Long userId = reset.getUser().getId();
        if (users.changePassword(userId, passwords.encode(newPassword)) != 1) {
            throw invalidToken();
        }
        refreshTokens.revokeAllForUser(userId);
        resetTokens.deleteAllForUser(userId);
        audit.record(userId, "PASSWORD_RESET", "ACCOUNT", userId);
    }

    @Transactional
    public void invalidateForUser(Long userId) {
        resetTokens.deleteAllForUser(userId);
    }

    @Scheduled(fixedDelayString = "${app.password-reset.cleanup-interval-ms:3600000}")
    @Transactional
    public void deleteExpiredTokens() {
        resetTokens.deleteExpired(Instant.now());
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
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password reset link is invalid or expired");
    }
}
