package com.healthcare.service;

import com.healthcare.entity.UserAccount;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class ReminderEmailService {
    private final JavaMailSender mailSender;
    private final String from;

    public ReminderEmailService(JavaMailSender mailSender, @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public void send(UserAccount recipient, long appointmentId, Instant startsAt, int leadMinutes) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient.getEmail());
        message.setSubject(leadMinutes == 1440 ? "Appointment reminder: tomorrow" : "Appointment reminder: in 1 hour");
        message.setText("This is a reminder that appointment #" + appointmentId + " starts at " + startsAt
                + " (UTC). Sign in to the healthcare demo to view your appointment.");
        mailSender.send(message);
    }
}
