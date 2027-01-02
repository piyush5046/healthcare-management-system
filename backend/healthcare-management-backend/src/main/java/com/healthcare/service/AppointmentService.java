package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.AppointmentReschedule;
import com.healthcare.entity.AppointmentRescheduleRequest;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Referral;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.AppointmentRescheduleRepository;
import com.healthcare.repository.AppointmentRescheduleRequestRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.ReferralRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentService {
    private static final long CHECK_IN_WINDOW_SECONDS = 30 * 60L;

    private final AppointmentRepository appointments;
    private final AppointmentRescheduleRepository reschedules;
    private final AppointmentRescheduleRequestRepository requests;
    private final AppointmentAccess access;
    private final DoctorRepository doctors;
    private final ReferralRepository referrals;
    private final UserAccountRepository users;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppointmentEmailService emails;
    private final AvailabilityService availability;
    private final AppointmentWaitlistService waitlist;
    private final TransactionTemplate transactions;

    public AppointmentService(AppointmentRepository appointments, AppointmentRescheduleRepository reschedules,
                              AppointmentRescheduleRequestRepository requests,
                              AppointmentAccess access, DoctorRepository doctors, ReferralRepository referrals,
                              UserAccountRepository users,
                              AuditService audit, NotificationService notifications, AppointmentEmailService emails,
                              AvailabilityService availability,
                              AppointmentWaitlistService waitlist,
                              PlatformTransactionManager transactionManager) {
        this.appointments = appointments;
        this.reschedules = reschedules;
        this.requests = requests;
        this.access = access;
        this.doctors = doctors;
        this.referrals = referrals;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
        this.emails = emails;
        this.availability = availability;
        this.waitlist = waitlist;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public record AppointmentResponse(Long id, Long patientId, Long doctorId, Instant startsAt,
                                      Instant checkedInAt, Appointment.Status status) {
        static AppointmentResponse from(Appointment appointment) {
            return new AppointmentResponse(appointment.getId(), appointment.getPatient().getId(),
                    appointment.getDoctor().getId(), appointment.getStartsAt(), appointment.getCheckedInAt(),
                    appointment.getStatus());
        }
    }

    public record RescheduleHistoryResponse(Long id, Long actorId, String actorRole, Instant previousStartsAt,
                                            Instant newStartsAt, Instant changedAt) {
        static RescheduleHistoryResponse from(AppointmentReschedule change) {
            return new RescheduleHistoryResponse(change.getId(), change.getActorId(), change.getActorRole(),
                    change.getPreviousStartsAt(), change.getNewStartsAt(), change.getChangedAt());
        }
    }

    public record RescheduleRequestResponse(Long id, Long appointmentId, Instant proposedStartsAt,
                                            AppointmentRescheduleRequest.Status status, Instant requestedAt,
                                            Instant resolvedAt) {
        static RescheduleRequestResponse from(AppointmentRescheduleRequest request) {
            return new RescheduleRequestResponse(request.getId(), request.getAppointment().getId(),
                    request.getProposedStartsAt(), request.getStatus(), request.getRequestedAt(), request.getResolvedAt());
        }
    }

    @Transactional
    public AppointmentResponse book(Long patientId, Long doctorId, Instant startsAt) {
        return book(patientId, doctorId, startsAt, null);
    }

    @Transactional
    public AppointmentResponse book(Long patientId, Long doctorId, Instant startsAt, Long referralId) {
        validateSlot(startsAt);
        Doctor doctor = doctors.findByIdForUpdate(doctorId)
                .filter(value -> value.getUser().isAccountActive())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        validateSlot(startsAt);
        Referral referral = null;
        if (referralId != null) {
            referral = referrals.findByIdForUpdate(referralId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!referral.getAppointment().getPatient().getId().equals(patientId)
                    || !referral.getReceivingDoctor().getId().equals(doctorId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (referral.getStatus() != Referral.Status.ACCEPTED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Only accepted referrals can be booked with the specialist");
            }
        }
        requireAvailableSlot(doctorId, startsAt);
        UserAccount patient = users.findById(patientId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Appointment appointment = appointments.save(new Appointment(patient, doctor, startsAt));
        if (referral != null) {
            referral.scheduleSpecialistVisit(appointment, startsAt, Instant.now());
            audit.record(patientId, "REFERRAL_SPECIALIST_VISIT_BOOKED", "REFERRAL", referral.getId());
            notifyReferralParticipants(referral);
        }
        audit.record(patientId, "APPOINTMENT_BOOKED", "APPOINTMENT", appointment.getId());
        notifications.send(patientId, Notification.Type.APPOINTMENT_BOOKED, appointment.getId());
        notifications.send(doctor.getUser().getId(), Notification.Type.APPOINTMENT_BOOKED, appointment.getId());
        emails.sendBookingConfirmation(patient, appointment.getId(), startsAt);
        emails.sendBookingConfirmation(doctor.getUser(), appointment.getId(), startsAt);
        return AppointmentResponse.from(appointment);
    }

    @Transactional(propagation = Propagation.NEVER)
    public AppointmentResponse checkIn(Long id, Long patientId) {
        Long doctorId = appointments.findDoctorIdForPatient(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transactions.execute(status -> {
            doctors.findByIdForUpdate(doctorId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            Appointment appointment = appointments.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!appointment.getPatient().getId().equals(patientId)
                    || !appointment.getDoctor().getId().equals(doctorId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (appointment.getCheckedInAt() != null) {
                return AppointmentResponse.from(appointment);
            }
            if (appointment.getStatus() != Appointment.Status.SCHEDULED
                    && appointment.getStatus() != Appointment.Status.CONFIRMED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This appointment cannot be checked in");
            }
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
            if (now.isBefore(appointment.getStartsAt().minusSeconds(CHECK_IN_WINDOW_SECONDS))
                    || now.isAfter(appointment.getStartsAt().plusSeconds(CHECK_IN_WINDOW_SECONDS))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Check-in is available from 30 minutes before until 30 minutes after the appointment start");
            }
            appointment.checkIn(now);
            audit.record(patientId, "APPOINTMENT_CHECKED_IN", "APPOINTMENT", id);
            notifications.send(appointment.getDoctor().getUser().getId(),
                    Notification.Type.APPOINTMENT_STATUS_CHANGED, id);
            return AppointmentResponse.from(appointment);
        });
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> waitingRoom(Long doctorUserId) {
        return appointments.findWaitingRoom(doctorUserId,
                        List.of(Appointment.Status.SCHEDULED, Appointment.Status.CONFIRMED))
                .stream().map(AppointmentResponse::from).toList();
    }

    @Transactional(propagation = Propagation.NEVER)
    public AppointmentResponse reschedule(Long id, Long patientId, Instant startsAt) {
        validateSlot(startsAt);
        // Resolve the immutable doctor before starting the transaction, so the doctor lock is acquired first.
        Long doctorId = appointments.findDoctorIdForPatient(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transactions.execute(status -> {
            Doctor doctor = doctors.findByIdForUpdate(doctorId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            Appointment appointment = appointments.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!appointment.getPatient().getId().equals(patientId) || !appointment.getDoctor().getId().equals(doctorId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (appointment.getStatus() != Appointment.Status.SCHEDULED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only scheduled appointments can be rescheduled");
            }
            validateSlot(startsAt);
            requireAvailableSlot(doctorId, startsAt);
            Instant previousStartsAt = appointment.getStartsAt();
            reschedules.save(new AppointmentReschedule(appointment, patientId, appointment.getPatient().getRole(),
                    previousStartsAt, startsAt));
            appointment.setStartsAt(startsAt);
            updateLinkedReferralSchedule(appointment, startsAt, patientId);
            waitlist.notifySlotAvailable(doctorId, previousStartsAt);
            audit.record(patientId, "APPOINTMENT_RESCHEDULED", "APPOINTMENT", id);
            notifications.send(patientId, Notification.Type.APPOINTMENT_RESCHEDULED, id);
            notifications.send(doctor.getUser().getId(), Notification.Type.APPOINTMENT_RESCHEDULED, id);
            emails.sendRescheduled(doctor.getUser(), id, startsAt);
            return AppointmentResponse.from(appointment);
        });
    }

    @Transactional
    public List<RescheduleHistoryResponse> rescheduleHistory(Long id, Authentication auth) {
        access.forParticipant(id, auth);
        audit.record((Long) auth.getPrincipal(), "APPOINTMENT_RESCHEDULE_HISTORY_READ", "APPOINTMENT", id);
        return reschedules.findByAppointmentIdOrderByIdDesc(id).stream().map(RescheduleHistoryResponse::from).toList();
    }

    @Transactional
    public List<RescheduleRequestResponse> rescheduleRequests(Long id, Authentication auth) {
        access.forParticipant(id, auth);
        audit.record((Long) auth.getPrincipal(), "APPOINTMENT_RESCHEDULE_REQUESTS_READ", "APPOINTMENT", id);
        return requests.findByAppointmentIdOrderByIdDesc(id).stream().map(RescheduleRequestResponse::from).toList();
    }

    @Transactional(propagation = Propagation.NEVER)
    public RescheduleRequestResponse requestReschedule(Long id, Long patientId, Instant startsAt) {
        validateSlot(startsAt);
        Long doctorId = appointments.findDoctorIdForPatient(id, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transactions.execute(status -> {
            Doctor doctor = doctors.findByIdForUpdate(doctorId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            Appointment appointment = appointments.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!appointment.getPatient().getId().equals(patientId) || !appointment.getDoctor().getId().equals(doctorId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (appointment.getStatus() != Appointment.Status.CONFIRMED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only confirmed appointments can be requested");
            }
            if (requests.findByAppointmentIdAndStatus(id, AppointmentRescheduleRequest.Status.PENDING).isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A request is already pending");
            }
            validateSlot(startsAt);
            requireAvailableSlot(doctorId, startsAt);
            AppointmentRescheduleRequest request = requests.save(new AppointmentRescheduleRequest(appointment, startsAt));
            audit.record(patientId, "RESCHEDULE_REQUESTED", "APPOINTMENT_RESCHEDULE_REQUEST", request.getId());
            notifications.send(doctor.getUser().getId(), Notification.Type.RESCHEDULE_REQUESTED, id);
            emails.sendRescheduleRequested(doctor.getUser(), id, startsAt);
            return RescheduleRequestResponse.from(request);
        });
    }

    @Transactional(propagation = Propagation.NEVER)
    public RescheduleRequestResponse acceptRescheduleRequest(Long id, Long requestId, Long doctorUserId) {
        Long doctorId = appointments.findDoctorIdForDoctor(id, doctorUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transactions.execute(status -> {
            Doctor doctor = doctors.findByIdForUpdate(doctorId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            Appointment appointment = appointments.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!appointment.getDoctor().getId().equals(doctorId) || !doctor.getUser().getId().equals(doctorUserId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            AppointmentRescheduleRequest request = pendingRequest(id, requestId);
            if (appointment.getStatus() != Appointment.Status.CONFIRMED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Appointment is no longer confirmed");
            }
            Instant startsAt = request.getProposedStartsAt();
            if (!startsAt.isAfter(Instant.now())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Proposed slot has passed");
            }
            requireAvailableSlot(doctorId, startsAt);
            Instant previousStartsAt = appointment.getStartsAt();
            reschedules.save(new AppointmentReschedule(appointment, doctorUserId, doctor.getUser().getRole(),
                    previousStartsAt, startsAt));
            appointment.setStartsAt(startsAt);
            updateLinkedReferralSchedule(appointment, startsAt, doctorUserId);
            waitlist.notifySlotAvailable(doctorId, previousStartsAt);
            request.resolve(AppointmentRescheduleRequest.Status.ACCEPTED);
            audit.record(doctorUserId, "APPOINTMENT_RESCHEDULED", "APPOINTMENT", id);
            audit.record(doctorUserId, "RESCHEDULE_REQUEST_ACCEPTED", "APPOINTMENT_RESCHEDULE_REQUEST", requestId);
            notifications.send(appointment.getPatient().getId(), Notification.Type.RESCHEDULE_REQUEST_ACCEPTED, id);
            emails.sendRescheduled(appointment.getPatient(), id, startsAt);
            return RescheduleRequestResponse.from(request);
        });
    }

    @Transactional
    public RescheduleRequestResponse resolveRescheduleRequest(Long id, Long requestId, Authentication auth,
                                                               AppointmentRescheduleRequest.Status resolution) {
        Appointment appointment = appointments.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long userId = (Long) auth.getPrincipal();
        boolean withdrawing = resolution == AppointmentRescheduleRequest.Status.WITHDRAWN;
        boolean allowed = withdrawing
                ? hasRole(auth, "PATIENT") && appointment.getPatient().getId().equals(userId)
                : resolution == AppointmentRescheduleRequest.Status.DECLINED && hasRole(auth, "DOCTOR")
                    && appointment.getDoctor().getUser().getId().equals(userId);
        if (!allowed) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        AppointmentRescheduleRequest request = pendingRequest(id, requestId);
        request.resolve(resolution);
        audit.record(userId, "RESCHEDULE_REQUEST_" + resolution.name(), "APPOINTMENT_RESCHEDULE_REQUEST", requestId);
        Long recipient = withdrawing ? appointment.getDoctor().getUser().getId() : appointment.getPatient().getId();
        notifications.send(recipient, withdrawing ? Notification.Type.RESCHEDULE_REQUEST_WITHDRAWN
                : Notification.Type.RESCHEDULE_REQUEST_DECLINED, id);
        UserAccount recipientAccount = withdrawing ? appointment.getDoctor().getUser() : appointment.getPatient();
        emails.sendRescheduleRequestResolved(recipientAccount, id, resolution);
        return RescheduleRequestResponse.from(request);
    }

    private AppointmentRescheduleRequest pendingRequest(Long appointmentId, Long requestId) {
        AppointmentRescheduleRequest request = requests.findByIdAndAppointmentId(requestId, appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (request.getStatus() != AppointmentRescheduleRequest.Status.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Request is no longer pending");
        }
        return request;
    }

    private void validateSlot(Instant startsAt) {
        if (!startsAt.isAfter(Instant.now()) || !startsAt.isBefore(Instant.parse("9999-01-01T00:00:00Z"))
                || startsAt.getEpochSecond() % 60 != 0 || startsAt.getNano() != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a future 30-minute slot in the doctor's time zone");
        }
    }

    private void requireAvailableSlot(Long doctorId, Instant startsAt) {
        if (!availability.covers(doctorId, startsAt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Doctor is not available at this time");
        }
        if (waitlist.hasActiveOffer(doctorId, startsAt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slot is temporarily offered to a waitlisted patient");
        }
        if (appointments.existsByDoctorIdAndStartsAtAndStatusNot(doctorId, startsAt, Appointment.Status.CANCELLED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slot already booked");
        }
    }

    @Transactional
    public List<AppointmentResponse> list(Authentication auth) {
        Long userId = (Long) auth.getPrincipal();
        List<Appointment> result;
        if (hasRole(auth, "ADMIN")) {
            result = appointments.findAll();
        } else if (hasRole(auth, "DOCTOR")) {
            result = appointments.findByDoctorUserId(userId);
        } else {
            result = appointments.findByPatientId(userId);
        }
        result.forEach(appointment ->
                audit.record(userId, "APPOINTMENT_READ", "APPOINTMENT", appointment.getId()));
        return result.stream().map(AppointmentResponse::from).toList();
    }

    @Transactional(propagation = Propagation.NEVER)
    public AppointmentResponse changeStatus(Long id, Appointment.Status next, Authentication auth) {
        Long userId = (Long) auth.getPrincipal();
        Optional<Long> doctorIdForPatient = hasRole(auth, "PATIENT")
                ? appointments.findDoctorIdForPatient(id, userId) : Optional.empty();
        Long doctorId = doctorIdForPatient.or(() -> hasRole(auth, "DOCTOR")
                ? appointments.findDoctorIdForDoctor(id, userId) : Optional.empty())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transactions.execute(status -> {
            doctors.findByIdForUpdate(doctorId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            return changeStatusLocked(id, doctorId, next, auth);
        });
    }

    private AppointmentResponse changeStatusLocked(Long id, Long doctorId, Appointment.Status next, Authentication auth) {
        Appointment appointment = appointments.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long userId = (Long) auth.getPrincipal();
        boolean patient = hasRole(auth, "PATIENT") && appointment.getPatient().getId().equals(userId);
        boolean doctor = hasRole(auth, "DOCTOR") && appointment.getDoctor().getUser().getId().equals(userId);
        if ((!patient && !doctor) || !appointment.getDoctor().getId().equals(doctorId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Appointment.Status current = appointment.getStatus();
        boolean valid = next == Appointment.Status.CANCELLED
                && (current == Appointment.Status.SCHEDULED || current == Appointment.Status.CONFIRMED);
        valid = valid || doctor && ((current == Appointment.Status.SCHEDULED && next == Appointment.Status.CONFIRMED)
                || (current == Appointment.Status.CONFIRMED && next == Appointment.Status.COMPLETED));
        valid = valid || doctor && next == Appointment.Status.IN_PROGRESS
                && appointment.getCheckedInAt() != null
                && (current == Appointment.Status.SCHEDULED || current == Appointment.Status.CONFIRMED);
        valid = valid || doctor && current == Appointment.Status.IN_PROGRESS
                && next == Appointment.Status.COMPLETED;
        valid = valid || doctor && next == Appointment.Status.NO_SHOW
                && (current == Appointment.Status.SCHEDULED || current == Appointment.Status.CONFIRMED)
                && appointment.getCheckedInAt() == null
                && !appointment.getStartsAt().isAfter(Instant.now());
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid status transition");
        }
        appointment.setStatus(next);
        if (next == Appointment.Status.CANCELLED) {
            releaseLinkedReferralBooking(appointment, userId);
            waitlist.notifySlotAvailable(appointment.getDoctor().getId(), appointment.getStartsAt());
        }
        if (next == Appointment.Status.CANCELLED || next == Appointment.Status.IN_PROGRESS
                || next == Appointment.Status.COMPLETED
                || next == Appointment.Status.NO_SHOW) {
            requests.findByAppointmentIdAndStatus(id, AppointmentRescheduleRequest.Status.PENDING).ifPresent(request -> {
                request.resolve(AppointmentRescheduleRequest.Status.CLOSED);
                audit.record(userId, "RESCHEDULE_REQUEST_CLOSED", "APPOINTMENT_RESCHEDULE_REQUEST", request.getId());
            });
        }
        audit.record(userId, "APPOINTMENT_" + next.name(), "APPOINTMENT", id);
        Long recipient = patient ? appointment.getDoctor().getUser().getId() : appointment.getPatient().getId();
        notifications.send(recipient, Notification.Type.APPOINTMENT_STATUS_CHANGED, id);
        UserAccount recipientAccount = patient ? appointment.getDoctor().getUser() : appointment.getPatient();
        emails.sendStatusChanged(recipientAccount, id, appointment.getStartsAt(), next);
        return AppointmentResponse.from(appointment);
    }

    private void updateLinkedReferralSchedule(Appointment appointment, Instant startsAt, Long actorId) {
        referrals.findBySpecialistAppointmentIdForUpdate(appointment.getId()).ifPresent(referral -> {
            referral.rescheduleSpecialistVisit(startsAt, Instant.now());
            audit.record(actorId, "REFERRAL_SPECIALIST_VISIT_RESCHEDULED", "REFERRAL", referral.getId());
            notifyReferralParticipants(referral);
        });
    }

    private void releaseLinkedReferralBooking(Appointment appointment, Long actorId) {
        referrals.findBySpecialistAppointmentIdForUpdate(appointment.getId()).ifPresent(referral -> {
            referral.releaseSpecialistVisit(Instant.now());
            audit.record(actorId, "REFERRAL_SPECIALIST_VISIT_CANCELLED", "REFERRAL", referral.getId());
            notifyReferralParticipants(referral);
        });
    }

    private void notifyReferralParticipants(Referral referral) {
        Appointment sourceAppointment = referral.getAppointment();
        notifications.send(sourceAppointment.getPatient().getId(),
                Notification.Type.REFERRAL_STATUS_CHANGED, referral.getId());
        notifications.send(sourceAppointment.getDoctor().getUser().getId(),
                Notification.Type.REFERRAL_STATUS_CHANGED, referral.getId());
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
