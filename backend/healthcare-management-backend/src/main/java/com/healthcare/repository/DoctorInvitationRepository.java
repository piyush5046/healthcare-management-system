package com.healthcare.repository;

import com.healthcare.entity.DoctorInvitation;
import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

public interface DoctorInvitationRepository extends JpaRepository<DoctorInvitation, Long> {
    @Query("SELECT invitation.doctor.id FROM DoctorInvitation invitation WHERE invitation.tokenHash = :tokenHash")
    Optional<Long> findDoctorIdByTokenHash(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT invitation FROM DoctorInvitation invitation WHERE invitation.doctor.id = :doctorId")
    Optional<DoctorInvitation> findForUpdate(@Param("doctorId") Long doctorId);

    List<DoctorInvitation> findByDoctor_User_AccountActiveFalseOrderBySentAtDesc();

    @Query("SELECT invitation.doctor.id FROM DoctorInvitation invitation "
            + "WHERE invitation.deliveryStatus = :status AND invitation.encryptedToken IS NOT NULL "
            + "AND invitation.nextAttemptAt <= :now "
            + "AND (invitation.deliveryLeaseUntil IS NULL OR invitation.deliveryLeaseUntil <= :now) "
            + "ORDER BY invitation.nextAttemptAt, invitation.doctor.id")
    List<Long> findDueDeliveries(@Param("status") DeliveryStatus status, @Param("now") Instant now, Pageable page);
}
