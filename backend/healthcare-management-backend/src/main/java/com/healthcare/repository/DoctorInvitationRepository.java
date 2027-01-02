package com.healthcare.repository;

import com.healthcare.entity.DoctorInvitation;
import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorInvitationRepository extends JpaRepository<DoctorInvitation, Long> {
    @Query("SELECT invitation.doctor.id FROM DoctorInvitation invitation WHERE invitation.tokenHash = :tokenHash")
    Optional<Long> findDoctorIdByTokenHash(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT invitation FROM DoctorInvitation invitation WHERE invitation.doctor.id = :doctorId")
    Optional<DoctorInvitation> findForUpdate(@Param("doctorId") Long doctorId);

    List<DoctorInvitation> findByDoctor_User_AccountActiveFalseOrderBySentAtDesc();

    boolean existsByDoctor_IdAndTokenHashAndDeliveryStatusAndExpiresAtAfter(
            Long doctorId, String tokenHash, DeliveryStatus status, Instant now);

    @Modifying
    @Query("UPDATE DoctorInvitation invitation SET invitation.deliveryStatus = :result "
            + "WHERE invitation.doctor.id = :doctorId AND invitation.tokenHash = :tokenHash "
            + "AND invitation.deliveryStatus = :queued")
    int finishDelivery(@Param("doctorId") Long doctorId, @Param("tokenHash") String tokenHash,
                       @Param("queued") DeliveryStatus queued, @Param("result") DeliveryStatus result);
}
