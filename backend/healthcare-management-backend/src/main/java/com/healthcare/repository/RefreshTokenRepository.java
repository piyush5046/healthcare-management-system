package com.healthcare.repository;

import com.healthcare.entity.RefreshToken;
import java.time.Instant;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT token FROM RefreshToken token WHERE token.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("UPDATE RefreshToken token SET token.revokedAt = :revokedAt " +
            "WHERE token.familyId = :familyId AND token.revokedAt IS NULL")
    int revokeFamily(@Param("familyId") String familyId, @Param("revokedAt") Instant revokedAt);

    @Modifying
    @Query("UPDATE RefreshToken token SET token.revokedAt = :revokedAt " +
            "WHERE token.user.id = :userId AND token.revokedAt IS NULL")
    int revokeAllForUser(@Param("userId") Long userId, @Param("revokedAt") Instant revokedAt);

    @Query("SELECT CASE WHEN COUNT(token) > 0 THEN true ELSE false END FROM RefreshToken token " +
            "WHERE token.familyId = :familyId AND token.user.id = :userId " +
            "AND token.revokedAt IS NULL AND token.expiresAt > :now")
    boolean hasActiveFamily(@Param("familyId") String familyId, @Param("userId") Long userId,
                            @Param("now") Instant now);

    @Modifying
    @Transactional
    @Query("DELETE FROM RefreshToken token WHERE token.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
