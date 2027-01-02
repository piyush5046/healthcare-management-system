package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.AppointmentWaitlistEntry;
import com.healthcare.entity.AppointmentWaitlistEntry.Status;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.Notification;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.AppointmentWaitlistRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentWaitlistService {
    private static final long OFFER_WINDOW_MINUTES = 15;

    public record EntryResponse(Long id, Long doctorId, String doctorName, Instant startsAt,
                                Status status, Instant createdAt, Instant notifiedAt, Instant offerExpiresAt) {
        static EntryResponse from(AppointmentWaitlistEntry entry) {
            return new EntryResponse(entry.getId(), entry.getDoctor().getId(), entry.getDoctor().getName(),
                    entry.getStartsAt(), entry.getStatus(), entry.getCreatedAt(), entry.getNotifiedAt(),
                    entry.getOfferExpiresAt());
        }
    }

    public record JoinRequest(Long doctorId, Instant startsAt) { }
    public record ClaimResponse(Long appointmentId, EntryResponse waitlistEntry) { }

    private final AppointmentWaitlistRepository waitlist;
    private final DoctorRepository doctors;
    private final UserAccountRepository users;
    private final AppointmentRepository appointments;
    private final AvailabilityService availability;
    private final NotificationService notifications;
    private final AppointmentEmailService emails;
    private final AuditService audit;
    private final TransactionTemplate transactions;

    public AppointmentWaitlistService(AppointmentWaitlistRepository waitlist, DoctorRepository doctors,
                                      UserAccountRepository users, AppointmentRepository appointments,
                                      AvailabilityService availability, NotificationService notifications,
                                      AppointmentEmailService emails, AuditService audit,
                                      PlatformTransactionManager transactionManager) {
        this.waitlist = waitlist;
        this.doctors = doctors;
        this.users = users;
        this.appointments = appointments;
        this.availability = availability;
        this.notifications = notifications;
        this.emails = emails;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public List<EntryResponse> list(Long patientId) {
        return waitlist.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(EntryResponse::from).toList();
    }

    @Transactional
    public EntryResponse join(Long patientId, JoinRequest request) {
        if (request.doctorId() == null || request.startsAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a doctor and slot");
        }
        Doctor doctor = doctors.findByIdForUpdate(request.doctorId())
                .filter(value -> value.getUser().isAccountActive())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Instant startsAt = request.startsAt();
        if (!startsAt.isAfter(Instant.now()) || !availability.covers(doctor.getId(), startsAt)
                || !appointments.existsByDoctorIdAndStartsAtAndStatusNot(
                        doctor.getId(), startsAt, Appointment.Status.CANCELLED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Choose a future, occupied slot in the doctor's availability");
        }
        UserAccount patient = users.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        AppointmentWaitlistEntry entry = waitlist.findByPatientIdAndDoctorIdAndStartsAt(
                        patientId, doctor.getId(), startsAt)
                .map(existing -> {
                    if (existing.getStatus() != Status.WITHDRAWN) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already on this waitlist");
                    }
                    existing.rejoin();
                    return existing;
                })
                .orElseGet(() -> waitlist.save(new AppointmentWaitlistEntry(patient, doctor, startsAt)));
        audit.record(patientId, "WAITLIST_JOINED", "APPOINTMENT_WAITLIST", entry.getId());
        return EntryResponse.from(entry);
    }

    @Transactional
    public EntryResponse withdraw(Long patientId, Long id) {
        Long doctorId = waitlist.findDoctorIdById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        AppointmentWaitlistEntry entry = waitlist.findByIdAndPatientId(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (entry.getStatus() != Status.WAITING && entry.getStatus() != Status.OFFERED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This waitlist entry can no longer be withdrawn");
        }
        boolean offered = entry.getStatus() == Status.OFFERED;
        entry.withdraw();
        audit.record(patientId, "WAITLIST_WITHDRAWN", "APPOINTMENT_WAITLIST", id);
        if (offered) {
            offerNext(doctorId, entry.getStartsAt(), Instant.now());
        }
        return EntryResponse.from(entry);
    }

    @Transactional
    public ClaimResponse accept(Long patientId, Long id) {
        Long doctorId = waitlist.findDoctorIdById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Doctor doctor = doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        AppointmentWaitlistEntry entry = waitlist.findByIdAndPatientId(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Instant now = Instant.now();
        if (entry.getStatus() != Status.OFFERED || entry.getOfferExpiresAt() == null
                || !entry.getOfferExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This waitlist offer is no longer active");
        }
        if (!entry.getStartsAt().isAfter(now) || !availability.covers(doctorId, entry.getStartsAt())
                || appointments.existsByDoctorIdAndStartsAtAndStatusNot(
                        doctorId, entry.getStartsAt(), Appointment.Status.CANCELLED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The offered slot is no longer available");
        }
        UserAccount patient = users.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Appointment appointment = appointments.save(new Appointment(patient, doctor, entry.getStartsAt()));
        entry.markBooked();
        closeWaiting(doctorId, entry.getStartsAt());
        audit.record(patientId, "WAITLIST_OFFER_ACCEPTED", "APPOINTMENT_WAITLIST", id);
        audit.record(patientId, "APPOINTMENT_BOOKED", "APPOINTMENT", appointment.getId());
        notifications.send(patientId, Notification.Type.APPOINTMENT_BOOKED, appointment.getId());
        notifications.send(doctor.getUser().getId(), Notification.Type.APPOINTMENT_BOOKED, appointment.getId());
        emails.sendBookingConfirmation(patient, appointment.getId(), appointment.getStartsAt());
        emails.sendBookingConfirmation(doctor.getUser(), appointment.getId(), appointment.getStartsAt());
        return new ClaimResponse(appointment.getId(), EntryResponse.from(entry));
    }

    @Transactional
    public void notifySlotAvailable(Long doctorId, Instant startsAt) {
        if (!startsAt.isAfter(Instant.now())) {
            return;
        }
        doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!availability.covers(doctorId, startsAt)
                || appointments.existsByDoctorIdAndStartsAtAndStatusNot(
                        doctorId, startsAt, Appointment.Status.CANCELLED)
                || waitlist.existsByDoctorIdAndStartsAtAndStatus(doctorId, startsAt, Status.OFFERED)) {
            return;
        }
        offerNext(doctorId, startsAt, Instant.now());
    }

    public boolean hasActiveOffer(Long doctorId, Instant startsAt) {
        return waitlist.existsByDoctorIdAndStartsAtAndStatusAndOfferExpiresAtAfter(
                doctorId, startsAt, Status.OFFERED, Instant.now());
    }

    @Scheduled(fixedDelayString = "${app.waitlist.poll-interval-ms:60000}")
    public void dispatchExpiredOffers() {
        Instant now = Instant.now();
        for (Long id : waitlist.findExpiredOfferIds(Status.OFFERED, now)) {
            Optional<Long> doctorId = waitlist.findDoctorIdById(id);
            doctorId.ifPresent(value -> transactions.executeWithoutResult(
                    status -> expireOffer(value, id, now)));
        }
    }

    private void expireOffer(Long doctorId, Long id, Instant now) {
        doctors.findByIdForUpdate(doctorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        AppointmentWaitlistEntry entry = waitlist.findById(id).orElse(null);
        if (entry == null || entry.getStatus() != Status.OFFERED || entry.getOfferExpiresAt() == null
                || entry.getOfferExpiresAt().isAfter(now)) {
            return;
        }
        entry.expireOffer();
        offerNext(doctorId, entry.getStartsAt(), now);
    }

    private void offerNext(Long doctorId, Instant startsAt, Instant now) {
        List<AppointmentWaitlistEntry> waiting = waitlist.findByDoctorIdAndStartsAtAndStatusOrderByCreatedAtAscIdAsc(
                doctorId, startsAt, Status.WAITING);
        if (waiting.isEmpty()) return;
        if (!startsAt.isAfter(now) || !availability.covers(doctorId, startsAt)
                || appointments.existsByDoctorIdAndStartsAtAndStatusNot(
                        doctorId, startsAt, Appointment.Status.CANCELLED)) {
            waiting.forEach(AppointmentWaitlistEntry::close);
            return;
        }
        AppointmentWaitlistEntry next = waiting.get(0);
        next.offerSlot(now, now.plusSeconds(OFFER_WINDOW_MINUTES * 60));
        notifications.send(next.getPatient().getId(), Notification.Type.WAITLIST_SLOT_AVAILABLE, next.getId());
    }

    private void closeWaiting(Long doctorId, Instant startsAt) {
        waitlist.findByDoctorIdAndStartsAtAndStatusInOrderByCreatedAtAscIdAsc(
                doctorId, startsAt, List.of(Status.WAITING)).forEach(AppointmentWaitlistEntry::close);
    }
}
