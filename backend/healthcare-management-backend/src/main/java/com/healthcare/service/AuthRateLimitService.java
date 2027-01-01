package com.healthcare.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AuthRateLimitService {
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(1);
    private static final Duration FAILED_LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final Duration REGISTRATION_WINDOW = Duration.ofHours(1);
    private static final Duration EMAIL_REQUEST_WINDOW = Duration.ofHours(1);
    private static final Duration TOKEN_REDEMPTION_WINDOW = Duration.ofMinutes(1);
    private static final int MAX_ENTRIES = 50_000;

    private final Map<String, Window> windows = new HashMap<>();
    private final int loginIpAttempts;
    private final int failedLoginEmailAttempts;
    private final int registrationIpAttempts;
    private final int emailRequestIpAttempts;
    private final int tokenRedemptionIpAttempts;
    private long requests;

    public AuthRateLimitService(
            @Value("${app.auth-rate-limit.login-ip-max-attempts:30}") int loginIpAttempts,
            @Value("${app.auth-rate-limit.failed-login-email-max-attempts:5}") int failedLoginEmailAttempts,
            @Value("${app.auth-rate-limit.registration-ip-max-attempts:10}") int registrationIpAttempts,
            @Value("${app.auth-rate-limit.email-request-ip-max-attempts:10}") int emailRequestIpAttempts,
            @Value("${app.auth-rate-limit.token-redemption-ip-max-attempts:20}") int tokenRedemptionIpAttempts) {
        if (loginIpAttempts < 1 || failedLoginEmailAttempts < 1 || registrationIpAttempts < 1
                || emailRequestIpAttempts < 1 || tokenRedemptionIpAttempts < 1) {
            throw new IllegalArgumentException("Authentication rate limits must be positive");
        }
        this.loginIpAttempts = loginIpAttempts;
        this.failedLoginEmailAttempts = failedLoginEmailAttempts;
        this.registrationIpAttempts = registrationIpAttempts;
        this.emailRequestIpAttempts = emailRequestIpAttempts;
        this.tokenRedemptionIpAttempts = tokenRedemptionIpAttempts;
    }

    public synchronized void checkLogin(String clientAddress) {
        consume("login-ip:" + digest(clientAddress), loginIpAttempts, LOGIN_WINDOW);
    }

    public synchronized void checkRegistration(String clientAddress) {
        consume("registration-ip:" + digest(clientAddress), registrationIpAttempts, REGISTRATION_WINDOW);
    }

    public synchronized void checkPasswordResetRequest(String clientAddress) {
        consume("password-reset-request-ip:" + digest(clientAddress),
                emailRequestIpAttempts, EMAIL_REQUEST_WINDOW);
    }

    public synchronized void checkEmailVerificationRequest(String clientAddress) {
        consume("email-verification-request-ip:" + digest(clientAddress),
                emailRequestIpAttempts, EMAIL_REQUEST_WINDOW);
    }

    public synchronized void checkTokenRedemption(String clientAddress) {
        consume("token-redemption-ip:" + digest(clientAddress), tokenRedemptionIpAttempts, TOKEN_REDEMPTION_WINDOW);
    }

    public synchronized void recordFailedLogin(String email) {
        consume("failed-login-email:" + digest(AccountService.normalize(email)),
                failedLoginEmailAttempts, FAILED_LOGIN_WINDOW);
    }

    public synchronized void clearFailedLogin(String email) {
        windows.remove("failed-login-email:" + digest(AccountService.normalize(email)));
    }

    private void consume(String key, int limit, Duration duration) {
        long now = System.nanoTime();
        if ((++requests & 255) == 0 || windows.size() >= MAX_ENTRIES) {
            removeExpired(now);
        }

        long windowNanos = duration.toNanos();
        Window window = windows.get(key);
        if (window == null || now - window.startedAtNanos >= windowNanos) {
            if (window == null && windows.size() >= MAX_ENTRIES) {
                throw new RateLimitExceededException(secondsUntilNextSlot(now));
            }
            windows.put(key, new Window(now, 1, windowNanos));
            return;
        }
        if (window.attempts >= limit) {
            long remainingNanos = windowNanos - (now - window.startedAtNanos);
            long retryAfterSeconds = Math.max(1, (remainingNanos + 999_999_999L) / 1_000_000_000L);
            throw new RateLimitExceededException(retryAfterSeconds);
        }
        window.attempts++;
    }

    private void removeExpired(long now) {
        Iterator<Window> iterator = windows.values().iterator();
        while (iterator.hasNext()) {
            Window window = iterator.next();
            if (now - window.startedAtNanos >= window.windowNanos) {
                iterator.remove();
            }
        }
    }

    private long secondsUntilNextSlot(long now) {
        long remainingNanos = windows.values().stream()
                .mapToLong(window -> window.windowNanos - (now - window.startedAtNanos))
                .min()
                .orElse(Duration.ofMinutes(1).toNanos());
        return Math.max(1, (remainingNanos + 999_999_999L) / 1_000_000_000L);
    }

    private String digest(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static final class Window {
        private final long startedAtNanos;
        private final long windowNanos;
        private int attempts;

        private Window(long startedAtNanos, int attempts, long windowNanos) {
            this.startedAtNanos = startedAtNanos;
            this.attempts = attempts;
            this.windowNanos = windowNanos;
        }
    }
}
