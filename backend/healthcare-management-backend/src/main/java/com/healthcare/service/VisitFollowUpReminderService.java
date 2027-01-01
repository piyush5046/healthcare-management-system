package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Notification;
import com.healthcare.repository.VisitSummaryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class VisitFollowUpReminderService {
    private static final int BATCH_SIZE = 100;

    private final VisitSummaryRepository summaries;
    private final NotificationService notifications;
    private final TransactionTemplate transactions;

    public VisitFollowUpReminderService(VisitSummaryRepository summaries, NotificationService notifications,
                                       PlatformTransactionManager transactionManager) {
        this.summaries = summaries;
        this.notifications = notifications;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${app.reminders.poll-interval-ms:60000}")
    public void dispatchDueReminders() {
        dispatchDueReminders(LocalDate.now(ZoneOffset.UTC));
    }

    public void dispatchDueReminders(LocalDate date) {
        for (Long id : summaries.findDueReminderIds(date, PageRequest.of(0, BATCH_SIZE))) {
            transactions.executeWithoutResult(status -> deliver(id, date));
        }
    }

    private void deliver(Long id, LocalDate date) {
        var locked = summaries.findByIdForUpdate(id);
        if (locked.isEmpty()) return;
        var summary = locked.get();
        Appointment appointment = summary.getAppointment();
        if (summary.getFollowUpReminderSentAt() != null || summary.getFollowUpDate() == null
                || summary.getFollowUpDate().isAfter(date)
                || appointment.getStatus() != Appointment.Status.COMPLETED) {
            return;
        }
        summary.markFollowUpReminderSent(Instant.now().truncatedTo(ChronoUnit.MICROS));
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.VISIT_FOLLOW_UP_REMINDER, appointment.getId());
    }
}
