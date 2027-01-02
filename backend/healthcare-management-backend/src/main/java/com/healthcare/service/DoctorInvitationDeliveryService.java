package com.healthcare.service;

import com.healthcare.entity.DoctorInvitation;
import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import com.healthcare.repository.DoctorInvitationRepository;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class DoctorInvitationDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(DoctorInvitationDeliveryService.class);
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LEASE = Duration.ofMinutes(2);
    private final DoctorInvitationRepository invitations;
    private final InvitationTokenEncryption encryption;
    private final AppointmentEmailService emails;
    private final TransactionTemplate transactions;
    private final String frontendUrl;

    private record Claim(Long doctorId, String tokenHash, String leaseId, String encryptedToken,
                         String recipient) { }

    public DoctorInvitationDeliveryService(DoctorInvitationRepository invitations, InvitationTokenEncryption encryption,
                                           AppointmentEmailService emails, PlatformTransactionManager transactionManager,
                                           @Value("${app.frontend-url}") String frontendUrl) {
        this.invitations = invitations;
        this.encryption = encryption;
        this.emails = emails;
        this.transactions = new TransactionTemplate(transactionManager);
        this.frontendUrl = frontendUrl;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void invitationQueued(DoctorInvitationEmailRequested event) {
        dispatch(event.doctorId());
    }

    @Scheduled(fixedDelayString = "${app.invitation-outbox.poll-interval-ms:5000}")
    public void dispatchDue() {
        for (Long doctorId : invitations.findDueDeliveries(DeliveryStatus.QUEUED, Instant.now(), PageRequest.of(0, 20))) {
            dispatch(doctorId);
        }
    }

    private void dispatch(Long doctorId) {
        Claim claim = transactions.execute(status -> claim(doctorId, Instant.now()));
        if (claim == null) return;
        final String token;
        try {
            token = encryption.decrypt(claim.encryptedToken(), claim.doctorId(), claim.tokenHash());
        } catch (GeneralSecurityException error) {
            log.error("Cannot decrypt invitation delivery for doctor {}; check the outbox key", doctorId);
            finish(claim, false, "KEY_ERROR");
            return;
        }
        Boolean current = transactions.execute(status -> isCurrent(claim, Instant.now()));
        if (!Boolean.TRUE.equals(current)) return;
        String link = UriComponentsBuilder.fromUriString(frontendUrl).pathSegment("doctor-invitation")
                .fragment("token=" + token).build().toUriString();
        try {
            emails.sendDoctorInvitation(claim.recipient(), link);
        } catch (MailException error) {
            log.warn("Doctor invitation delivery attempt failed for doctor {} ({})", doctorId,
                    error.getClass().getSimpleName());
            finish(claim, false, "SMTP_ERROR");
            return;
        }
        finish(claim, true, null);
    }

    private Claim claim(Long doctorId, Instant now) {
        DoctorInvitation invitation = invitations.findForUpdate(doctorId).orElse(null);
        if (invitation == null || invitation.getDeliveryStatus() != DeliveryStatus.QUEUED
                || invitation.getEncryptedToken() == null || invitation.getNextAttemptAt() == null
                || invitation.getNextAttemptAt().isAfter(now)
                || (invitation.getDeliveryLeaseUntil() != null && invitation.getDeliveryLeaseUntil().isAfter(now))) {
            return null;
        }
        if (!invitation.getExpiresAt().isAfter(now)) {
            invitation.finishDelivery(DeliveryStatus.FAILED, "EXPIRED");
            return null;
        }
        if (invitation.getDeliveryAttempts() >= MAX_ATTEMPTS) {
            invitation.finishDelivery(DeliveryStatus.UNKNOWN, "INTERRUPTED");
            return null;
        }
        String leaseId = UUID.randomUUID().toString();
        invitation.claimDelivery(leaseId, now, now.plus(LEASE));
        return new Claim(doctorId, invitation.getTokenHash(), leaseId, invitation.getEncryptedToken(),
                invitation.getDoctor().getUser().getEmail());
    }

    private boolean isCurrent(Claim claim, Instant now) {
        return invitations.findForUpdate(claim.doctorId()).filter(invitation ->
                matches(invitation, claim) && invitation.getExpiresAt().isAfter(now)
                        && invitation.getDeliveryLeaseUntil().isAfter(now)).isPresent();
    }

    private void finish(Claim claim, boolean sent, String error) {
        transactions.executeWithoutResult(status -> invitations.findForUpdate(claim.doctorId()).ifPresent(invitation -> {
            if (!matches(invitation, claim)) return;
            Instant now = Instant.now();
            if (sent) {
                invitation.finishDelivery(DeliveryStatus.SENT, null);
            } else if ("KEY_ERROR".equals(error) || !invitation.getExpiresAt().isAfter(now)
                    || invitation.getDeliveryAttempts() >= MAX_ATTEMPTS) {
                invitation.finishDelivery(DeliveryStatus.FAILED,
                        !invitation.getExpiresAt().isAfter(now) ? "EXPIRED" : error);
            } else {
                Instant next = now.plusSeconds(60L << (invitation.getDeliveryAttempts() - 1));
                invitation.retryDelivery(next.isBefore(invitation.getExpiresAt()) ? next : invitation.getExpiresAt());
            }
        }));
    }

    private boolean matches(DoctorInvitation invitation, Claim claim) {
        return invitation.getDeliveryStatus() == DeliveryStatus.QUEUED
                && claim.tokenHash().equals(invitation.getTokenHash())
                && claim.leaseId().equals(invitation.getDeliveryLeaseId());
    }
}
