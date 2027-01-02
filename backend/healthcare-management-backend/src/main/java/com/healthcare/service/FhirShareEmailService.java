package com.healthcare.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class FhirShareEmailService {
    private final JavaMailSender mailSender;
    private final String from;

    public FhirShareEmailService(JavaMailSender mailSender, @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendVerificationCode(FhirShareVerificationEmailRequested request) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(request.recipient());
        message.setSubject("Verify access to a shared health record");
        message.setText("Your verification code is " + request.code()
                + ". It expires at " + request.expiresAt()
                + " (UTC). This email contains no health information.");
        mailSender.send(message);
    }
}
