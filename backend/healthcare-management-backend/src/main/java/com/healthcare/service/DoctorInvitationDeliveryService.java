package com.healthcare.service;

import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import com.healthcare.repository.DoctorInvitationRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DoctorInvitationDeliveryService {
    private final DoctorInvitationRepository invitations;

    public DoctorInvitationDeliveryService(DoctorInvitationRepository invitations) {
        this.invitations = invitations;
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public boolean isCurrent(Long doctorId, String tokenHash) {
        return invitations.existsByDoctor_IdAndTokenHashAndDeliveryStatusAndExpiresAtAfter(
                doctorId, tokenHash, DeliveryStatus.QUEUED, Instant.now());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finish(Long doctorId, String tokenHash, DeliveryStatus result) {
        invitations.finishDelivery(doctorId, tokenHash, DeliveryStatus.QUEUED, result);
    }
}
