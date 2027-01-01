package com.healthcare.repository;

import com.healthcare.entity.EmailVerificationToken;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, String> {
    @Query("SELECT MAX(token.createdAt) FROM EmailVerificationToken token WHERE token.user.id = :userId")
    Optional<Instant> latestCreatedAtForUser(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM EmailVerificationToken token WHERE token.user.id = :userId")
    int deleteAllForUser(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM EmailVerificationToken token " +
            "WHERE token.tokenHash = :tokenHash AND token.expiresAt > :now")
    int consumeValid(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM EmailVerificationToken token WHERE token.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
