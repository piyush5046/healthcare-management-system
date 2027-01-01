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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentWaitlistService {
    public record EntryResponse(Long id, Long doctorId, String doctorName, Instant startsAt,
                                Status status, Instant createdAt, Instant notifiedAt) {
        static EntryResponse from(AppointmentWaitlistEntry entry) {
            return new EntryResponse(entry.getId(), entry.getDoctor().getId(), entry.getDoctor().getName(),
                    entry.getStartsAt(), entry.getStatus(), entry.getCreatedAt(), entry.getNotifiedAt());
        }
    }

    public record JoinRequest(Long doctorId, Instant startsAt) { }

    private final AppointmentWaitlistRepository waitlist;
    private final DoctorRepository doctors;
    private final UserAccountRepository users;
    private final AppointmentRepository appointments;
    private final AvailabilityService availability;
    private final NotificationService notifications;
    private final AuditService audit;

    public AppointmentWaitlistService(AppointmentWaitlistRepository waitlist, DoctorRepository doctors,
                                      UserAccountRepository users, AppointmentRepository appointments,
                                      AvailabilityService availability, NotificationService notifications,
                                      AuditService audit) {
        this.waitlist = waitlist;
        this.doctors = doctors;
        this.users = users;
        this.appointments = appointments;
        this.availability = availability;
        this.notifications = notifications;
        this.audit = audit;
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
        AppointmentWaitlistEntry entry = waitlist.findByIdAndPatientId(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (entry.getStatus() == Status.WITHDRAWN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Waitlist entry is already withdrawn");
        }
        entry.withdraw();
        audit.record(patientId, "WAITLIST_WITHDRAWN", "APPOINTMENT_WAITLIST", id);
        return EntryResponse.from(entry);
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
                        doctorId, startsAt, Appointment.Status.CANCELLED)) {
            return;
        }
        List<AppointmentWaitlistEntry> entries = waitlist.findByDoctorIdAndStartsAtAndStatusOrderById(
                doctorId, startsAt, Status.WAITING);
        Instant now = Instant.now();
        for (AppointmentWaitlistEntry entry : entries) {
            entry.notifySlotAvailable(now);
            notifications.send(entry.getPatient().getId(), Notification.Type.WAITLIST_SLOT_AVAILABLE, entry.getId());
        }
    }
}
