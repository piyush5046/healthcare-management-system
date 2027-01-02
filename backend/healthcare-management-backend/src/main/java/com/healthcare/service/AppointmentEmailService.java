package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.AppointmentRescheduleRequest;
import com.healthcare.entity.DoctorInvitation.DeliveryStatus;
import com.healthcare.entity.UserAccount;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class AppointmentEmailService {
    private static final Logger log = LoggerFactory.getLogger(AppointmentEmailService.class);
    private final JavaMailSender mailSender;
    private final String from;
    private final DoctorInvitationDeliveryService invitationDelivery;

    public AppointmentEmailService(JavaMailSender mailSender, @Value("${spring.mail.username}") String from,
                                   DoctorInvitationDeliveryService invitationDelivery) {
        this.mailSender = mailSender;
        this.from = from;
        this.invitationDelivery = invitationDelivery;
    }

    public void sendReminder(UserAccount recipient, long appointmentId, Instant startsAt, int leadMinutes) {
        String reminderAt = leadMinutes == 1440 ? "tomorrow" : "in 1 hour";
        send(recipient, "Appointment reminder: " + reminderAt,
                "This is a reminder that appointment #" + appointmentId + " starts at " + startsAt
                        + " (UTC). Sign in to the healthcare demo to view your appointment.");
    }

    public void sendBookingConfirmation(UserAccount recipient, long appointmentId, Instant startsAt) {
        send(recipient, "Appointment booked: #" + appointmentId,
                "Appointment #" + appointmentId + " is booked for " + startsAt
                        + " (UTC). Sign in to the healthcare demo to view your appointment.");
    }

    public void sendRescheduled(UserAccount recipient, long appointmentId, Instant startsAt) {
        send(recipient, "Appointment rescheduled: #" + appointmentId,
                "Appointment #" + appointmentId + " has been rescheduled to " + startsAt
                        + " (UTC). Sign in to the healthcare demo to view your appointment.");
    }

    public void sendStatusChanged(UserAccount recipient, long appointmentId, Instant startsAt,
                                  Appointment.Status status) {
        send(recipient, "Appointment update: #" + appointmentId,
                "Appointment #" + appointmentId + " is now " + status.name().toLowerCase().replace('_', ' ')
                        + " and is scheduled for " + startsAt
                        + " (UTC). Sign in to the healthcare demo to view your appointment.");
    }

    public void sendRescheduleRequested(UserAccount recipient, long appointmentId, Instant proposedStartsAt) {
        send(recipient, "Appointment change requested: #" + appointmentId,
                "A change to appointment #" + appointmentId + " was requested for " + proposedStartsAt
                        + " (UTC). Sign in to review the request.");
    }

    public void sendRescheduleRequestResolved(UserAccount recipient, long appointmentId,
                                              AppointmentRescheduleRequest.Status status) {
        send(recipient, "Appointment change request update: #" + appointmentId,
                "The reschedule request for appointment #" + appointmentId + " was "
                        + status.name().toLowerCase() + ". Sign in to view the appointment.");
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendPasswordReset(PasswordResetEmailRequested request) {
        send(request.recipient(), "Reset your healthcare demo password",
                "Use this link to reset your password:\n" + request.resetLink()
                        + "\n\nThis link expires in 30 minutes. If you did not request a reset, you can ignore this email.");
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendEmailVerification(EmailVerificationEmailRequested request) {
        send(request.recipient(), "Verify your healthcare demo email",
                "Use this link to verify your email address:\n" + request.verificationLink()
                        + "\n\nThis link expires in 24 hours. If you did not expect this email, you can ignore it.");
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendDoctorInvitation(DoctorInvitationEmailRequested request) {
        if (!invitationDelivery.isCurrent(request.doctorId(), request.tokenHash())) return;
        try {
            send(request.recipient(), "Activate your healthcare demo doctor account",
                    "Use this link to verify your email and choose your password:\n" + request.invitationLink()
                            + "\n\nThis link expires in 24 hours. Only the most recent invitation link works."
                            + " If you did not expect this email, you can ignore it.");
        } catch (MailException error) {
            log.warn("Doctor invitation delivery failed for doctor {} ({})", request.doctorId(),
                    error.getClass().getSimpleName());
            invitationDelivery.finish(request.doctorId(), request.tokenHash(), DeliveryStatus.FAILED);
            return;
        }
        invitationDelivery.finish(request.doctorId(), request.tokenHash(), DeliveryStatus.SENT);
    }

    private void send(UserAccount recipient, String subject, String text) {
        send(recipient.getEmail(), subject, text);
    }

    private void send(String recipient, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }
}
