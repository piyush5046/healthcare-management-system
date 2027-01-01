package com.healthcare.repository;

import com.healthcare.entity.UserAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByEmail(String email);
    boolean existsByEmail(String email);

    @Modifying
    @Query("UPDATE UserAccount account SET account.passwordHash = :passwordHash, " +
            "account.tokenVersion = account.tokenVersion + 1 WHERE account.id = :userId")
    int changePassword(@Param("userId") Long userId, @Param("passwordHash") String passwordHash);
}
