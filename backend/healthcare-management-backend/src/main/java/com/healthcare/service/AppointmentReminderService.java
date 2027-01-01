package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.AppointmentReminder;
import com.healthcare.entity.Notification;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentReminderRepository;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.service.NotificationPreferenceService.Preferences;
import java.time.Instant;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AppointmentReminderService {
    private record ReminderWindow(int leadMinutes, Notification.Type type) { }

    private static final int DELIVERY_WINDOW_MINUTES = 5;
    private static final List<ReminderWindow> WINDOWS = List.of(
            new ReminderWindow(24 * 60, Notification.Type.APPOINTMENT_REMINDER_24_HOURS),
            new ReminderWindow(60, Notification.Type.APPOINTMENT_REMINDER_1_HOUR));
    private static final List<Appointment.Status> ACTIVE_STATUSES =
            List.of(Appointment.Status.SCHEDULED, Appointment.Status.CONFIRMED);

    private final AppointmentRepository appointments;
    private final AppointmentReminderRepository reminders;
    private final NotificationService notifications;
    private final AppointmentEmailService emails;
    private final NotificationPreferenceService preferences;
    private final TransactionTemplate transactions;

    public AppointmentReminderService(AppointmentRepository appointments, AppointmentReminderRepository reminders,
                                      NotificationService notifications, AppointmentEmailService emails,
                                      NotificationPreferenceService preferences,
                                      PlatformTransactionManager transactionManager) {
        this.appointments = appointments;
        this.reminders = reminders;
        this.notifications = notifications;
        this.emails = emails;
        this.preferences = preferences;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${app.reminders.poll-interval-ms:60000}")
    public void dispatchDueReminders() {
        dispatchDueReminders(Instant.now());
    }

    public void dispatchDueReminders(Instant now) {
        for (ReminderWindow window : WINDOWS) {
            Instant from = now.plusSeconds((long) (window.leadMinutes() - DELIVERY_WINDOW_MINUTES) * 60);
            Instant through = now.plusSeconds((long) window.leadMinutes() * 60);
            List<Appointment> due = appointments.findByStartsAtGreaterThanAndStartsAtLessThanEqualAndStatusIn(
                    from, through, ACTIVE_STATUSES);
            for (Appointment appointment : due) {
                Long appointmentId = appointment.getId();
                Instant expectedStartsAt = appointment.getStartsAt();
                transactions.executeWithoutResult(status ->
                        deliver(appointmentId, expectedStartsAt, window, now));
            }
        }
    }

    private void deliver(Long appointmentId, Instant expectedStartsAt, ReminderWindow window, Instant now) {
        var current = appointments.findByIdForUpdate(appointmentId);
        if (current.isEmpty()) return;
        Appointment appointment = current.get();
        if (!ACTIVE_STATUSES.contains(appointment.getStatus())
                || !appointment.getStartsAt().equals(expectedStartsAt)
                || reminders.existsByAppointmentIdAndAppointmentStartsAtAndLeadMinutes(
                        appointmentId, expectedStartsAt, window.leadMinutes())) {
            return;
        }
        reminders.save(new AppointmentReminder(appointment, expectedStartsAt, window.leadMinutes(), now));
        send(appointment.getPatient(), preferences.get(appointment.getPatient().getId()), appointmentId,
                expectedStartsAt, window);
        UserAccount doctor = appointment.getDoctor().getUser();
        send(doctor, preferences.get(doctor.getId()), appointmentId, expectedStartsAt, window);
    }

    private void send(UserAccount recipient, Preferences preference, Long appointmentId,
                      Instant startsAt, ReminderWindow window) {
        boolean inApp = window.leadMinutes() == 1440 ? preference.inApp24Hours() : preference.inApp1Hour();
        boolean email = window.leadMinutes() == 1440 ? preference.email24Hours() : preference.email1Hour();
        if (inApp) notifications.send(recipient.getId(), window.type(), appointmentId);
        if (email) emails.sendReminder(recipient, appointmentId, startsAt, window.leadMinutes());
    }
}
