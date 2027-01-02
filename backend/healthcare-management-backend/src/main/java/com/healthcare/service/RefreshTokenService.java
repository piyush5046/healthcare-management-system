package com.healthcare.service;

import com.healthcare.entity.RefreshToken;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {
    public static final Duration TOKEN_LIFETIME = Duration.ofDays(30);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokens;

    public RefreshTokenService(RefreshTokenRepository refreshTokens) {
        this.refreshTokens = refreshTokens;
    }

    @Transactional
    public Session createSession(UserAccount user) {
        String rawToken = newToken();
        String familyId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        refreshTokens.saveAndFlush(new RefreshToken(
                hash(rawToken), user, familyId, user.getTokenVersion(), now, now.plus(TOKEN_LIFETIME)));
        return new Session(user, rawToken, familyId);
    }

    @Transactional
    public Optional<Session> rotate(String rawToken) {
        if (!isUsableToken(rawToken)) {
            return Optional.empty();
        }
        RefreshToken current = refreshTokens.findByTokenHashForUpdate(hash(rawToken)).orElse(null);
        if (current == null) {
            return Optional.empty();
        }

        Instant now = Instant.now();
        UserAccount user = current.getUser();
        if (current.getRevokedAt() != null || !current.getExpiresAt().isAfter(now)) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            return Optional.empty();
        }
        if (!user.isAccountActive() || current.getConsumedAt() != null || current.getTokenVersion() != user.getTokenVersion()) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            return Optional.empty();
        }

        current.consume(now);
        String nextRawToken = newToken();
        refreshTokens.saveAndFlush(new RefreshToken(
                hash(nextRawToken), user, current.getFamilyId(), current.getTokenVersion(),
                now, current.getExpiresAt()));
        return Optional.of(new Session(user, nextRawToken, current.getFamilyId()));
    }

    @Transactional
    public void revoke(String rawToken) {
        if (!isUsableToken(rawToken)) {
            return;
        }
        refreshTokens.findByTokenHashForUpdate(hash(rawToken)).ifPresent(token ->
                refreshTokens.revokeFamily(token.getFamilyId(), Instant.now()));
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        refreshTokens.revokeAllForUser(userId, Instant.now());
    }

    @Transactional(readOnly = true)
    public boolean hasActiveFamily(String familyId, Long userId) {
        return refreshTokens.hasActiveFamily(familyId, userId, Instant.now());
    }

    @Scheduled(fixedDelayString = "${app.refresh-token.cleanup-interval-ms:3600000}")
    @Transactional
    public void deleteExpiredTokens() {
        refreshTokens.deleteExpired(Instant.now());
    }

    private static boolean isUsableToken(String token) {
        return token != null && token.length() >= 32 && token.length() <= 128;
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record Session(UserAccount user, String refreshToken, String familyId) {
    }
}
