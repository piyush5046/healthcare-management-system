package com.healthcare.service;

import com.healthcare.entity.Doctor;
import com.healthcare.entity.DoctorInvitation;
import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.DoctorInvitationRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.EmailVerificationTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class DoctorInvitationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration LIFETIME = Duration.ofHours(24);
    private static final Duration DELIVERY_UNCERTAIN_AFTER = Duration.ofMinutes(5);
    private final DoctorRepository doctors;
    private final DoctorInvitationRepository invitations;
    private final AccountService accounts;
    private final PasswordEncoder passwords;
    private final PasswordResetService passwordResets;
    private final EmailVerificationTokenRepository verificationTokens;
    private final RefreshTokenService refreshTokens;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final String frontendUrl;

    public DoctorInvitationService(DoctorRepository doctors, DoctorInvitationRepository invitations,
                                   AccountService accounts, PasswordEncoder passwords,
                                   PasswordResetService passwordResets, EmailVerificationTokenRepository verificationTokens,
                                   RefreshTokenService refreshTokens, ApplicationEventPublisher events,
                                   AuditService audit, @Value("${app.frontend-url}") String frontendUrl) {
        this.doctors = doctors;
        this.invitations = invitations;
        this.accounts = accounts;
        this.passwords = passwords;
        this.passwordResets = passwordResets;
        this.verificationTokens = verificationTokens;
        this.refreshTokens = refreshTokens;
        this.events = events;
        this.audit = audit;
        this.frontendUrl = frontendUrl;
    }

    public record InvitationResponse(Long doctorId, String name, String email, Instant sentAt,
                                     Instant expiresAt, String status, DeliveryStatus deliveryStatus) { }

    @Transactional
    public Doctor create(String email, String name, String specialization, Long actorId) {
        UserAccount user = accounts.createInvitedDoctor(email);
        Doctor doctor = doctors.saveAndFlush(new Doctor(user, name.trim(), specialization.trim()));
        issue(doctor, null);
        audit.record(actorId, "DOCTOR_CREATED", "DOCTOR", doctor.getId());
        audit.record(actorId, "DOCTOR_INVITED", "DOCTOR", doctor.getId());
        return doctor;
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> list() {
        Instant now = Instant.now();
        return invitations.findByDoctor_User_AccountActiveFalseOrderBySentAtDesc().stream()
                .map(invitation -> response(invitation, now)).toList();
    }

    @Transactional
    public InvitationResponse resend(Long doctorId, Long actorId) {
        Doctor doctor = pendingDoctor(doctorId);
        DoctorInvitation invitation = invitations.findForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        issue(doctor, invitation);
        audit.record(actorId, "DOCTOR_INVITATION_RESENT", "DOCTOR", doctorId);
        return response(invitation, Instant.now());
    }

    @Transactional
    public void revoke(Long doctorId, Long actorId) {
        pendingDoctor(doctorId);
        DoctorInvitation invitation = invitations.findForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (invitation.getRevokedAt() == null) {
            invitation.revoke(Instant.now());
            audit.record(actorId, "DOCTOR_INVITATION_REVOKED", "DOCTOR", doctorId);
        }
    }

    @Transactional
    public void accept(String token, String password) {
        AccountService.validatePassword(password);
        String hash = hash(token);
        Long doctorId = invitations.findDoctorIdByTokenHash(hash).orElseThrow(DoctorInvitationService::invalid);
        Doctor doctor = doctors.findByIdForUpdate(doctorId).orElseThrow(DoctorInvitationService::invalid);
        DoctorInvitation invitation = invitations.findForUpdate(doctorId).orElseThrow(DoctorInvitationService::invalid);
        Instant now = Instant.now();
        if (doctor.getUser().isAccountActive() || invitation.getRevokedAt() != null
                || !hash.equals(invitation.getTokenHash()) || !invitation.getExpiresAt().isAfter(now)) {
            throw invalid();
        }
        UserAccount user = doctor.getUser();
        user.activateInvitation(passwords.encode(password));
        passwordResets.invalidateForUser(user.getId());
        verificationTokens.deleteAllForUser(user.getId());
        refreshTokens.revokeAllForUser(user.getId());
        invitations.delete(invitation);
        audit.record(user.getId(), "DOCTOR_INVITATION_ACCEPTED", "DOCTOR", doctorId);
    }

    private Doctor pendingDoctor(Long doctorId) {
        Doctor doctor = doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (doctor.getUser().isAccountActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Doctor account is already active");
        }
        return doctor;
    }

    private void issue(Doctor doctor, DoctorInvitation invitation) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now();
        if (invitation == null) {
            invitation = new DoctorInvitation(doctor, hash(token), now, now.plus(LIFETIME));
        } else {
            invitation.resend(hash(token), now, now.plus(LIFETIME));
        }
        invitations.saveAndFlush(invitation);
        String link = UriComponentsBuilder.fromUriString(frontendUrl).pathSegment("doctor-invitation")
                .fragment("token=" + token).build().toUriString();
        events.publishEvent(new DoctorInvitationEmailRequested(doctor.getId(), invitation.getTokenHash(),
                doctor.getUser().getEmail(), link));
    }

    private static InvitationResponse response(DoctorInvitation invitation, Instant now) {
        Doctor doctor = invitation.getDoctor();
        String status = invitation.getRevokedAt() != null ? "REVOKED"
                : invitation.getExpiresAt().isAfter(now) ? "PENDING" : "EXPIRED";
        DeliveryStatus deliveryStatus = invitation.getDeliveryStatus();
        if (deliveryStatus == DeliveryStatus.QUEUED
                && !invitation.getSentAt().plus(DELIVERY_UNCERTAIN_AFTER).isAfter(now)) {
            deliveryStatus = DeliveryStatus.UNKNOWN;
        }
        return new InvitationResponse(doctor.getId(), doctor.getName(), doctor.getUser().getEmail(),
                invitation.getSentAt(), invitation.getExpiresAt(), status, deliveryStatus);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation link is invalid or expired");
    }
}
