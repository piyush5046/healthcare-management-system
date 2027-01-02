package com.healthcare.repository;

import com.healthcare.entity.PatientFhirShareAccessSession;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientFhirShareAccessSessionRepository
        extends JpaRepository<PatientFhirShareAccessSession, Long> {
    Optional<PatientFhirShareAccessSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    @Modifying
    @Query("DELETE FROM PatientFhirShareAccessSession session WHERE session.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
