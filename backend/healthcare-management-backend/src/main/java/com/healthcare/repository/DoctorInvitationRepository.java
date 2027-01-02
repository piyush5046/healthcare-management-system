package com.healthcare.repository;

import com.healthcare.entity.DoctorInvitation;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorInvitationRepository extends JpaRepository<DoctorInvitation, Long> {
    @Query("SELECT invitation.doctor.id FROM DoctorInvitation invitation WHERE invitation.tokenHash = :tokenHash")
    Optional<Long> findDoctorIdByTokenHash(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT invitation FROM DoctorInvitation invitation WHERE invitation.doctor.id = :doctorId")
    Optional<DoctorInvitation> findForUpdate(@Param("doctorId") Long doctorId);

    List<DoctorInvitation> findByDoctor_User_AccountActiveFalseOrderBySentAtDesc();
}
