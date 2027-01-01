package com.healthcare.service;

import com.healthcare.entity.FollowUpTask;
import com.healthcare.entity.Notification;
import com.healthcare.repository.FollowUpTaskRepository;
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
public class FollowUpTaskReminderService {
    private static final int BATCH_SIZE = 100;

    private final FollowUpTaskRepository tasks;
    private final NotificationService notifications;
    private final TransactionTemplate transactions;

    public FollowUpTaskReminderService(FollowUpTaskRepository tasks, NotificationService notifications,
                                       PlatformTransactionManager transactionManager) {
        this.tasks = tasks;
        this.notifications = notifications;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${app.reminders.poll-interval-ms:60000}")
    public void dispatchDueReminders() {
        dispatchDueReminders(LocalDate.now(ZoneOffset.UTC));
    }

    public void dispatchDueReminders(LocalDate date) {
        for (Long id : tasks.findDueReminderIds(FollowUpTask.Status.OPEN, date, PageRequest.of(0, BATCH_SIZE))) {
            transactions.executeWithoutResult(status -> deliver(id, date));
        }
    }

    private void deliver(Long id, LocalDate date) {
        var locked = tasks.findByIdForUpdate(id);
        if (locked.isEmpty()) return;
        FollowUpTask task = locked.get();
        if (task.getStatus() != FollowUpTask.Status.OPEN || task.getDueDate().isAfter(date)
                || task.getDueReminderSentAt() != null) {
            return;
        }
        task.markDueReminderSent(Instant.now().truncatedTo(ChronoUnit.MICROS));
        notifications.send(task.getAppointment().getPatient().getId(),
                Notification.Type.FOLLOW_UP_TASK_DUE, task.getAppointment().getId());
    }
}
