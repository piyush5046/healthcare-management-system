package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.DoctorAvailability;
import com.healthcare.entity.DoctorTimeOff;
import com.healthcare.entity.Notification;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.DoctorAvailabilityRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.DoctorTimeOffRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AvailabilityService {
    private final DoctorRepository doctors;
    private final DoctorAvailabilityRepository availability;
    private final AppointmentRepository appointments;
    private final DoctorTimeOffRepository timeOff;
    private final AuditService audit;
    private final NotificationService notifications;

    public AvailabilityService(DoctorRepository doctors, DoctorAvailabilityRepository availability,
                               AppointmentRepository appointments, DoctorTimeOffRepository timeOff, AuditService audit,
                               NotificationService notifications) {
        this.doctors = doctors;
        this.availability = availability;
        this.appointments = appointments;
        this.timeOff = timeOff;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record Window(@NotNull DayOfWeek day, @NotNull @Min(0) @Max(1410) Integer startMinute,
                         @NotNull @Min(30) @Max(1440) Integer endMinute) {
        static Window from(DoctorAvailability item) {
            return new Window(item.getDay(), item.getStartMinute(), item.getEndMinute());
        }
    }
    public record Schedule(@NotNull @Size(max = 336) List<@NotNull @Valid Window> windows) { }
    public record TimeOffRequest(@NotNull LocalDate date, @NotNull @Min(0) @Max(1410) Integer startMinute,
                                 @NotNull @Min(30) @Max(1440) Integer endMinute) { }
    public record TimeOffResponse(Long id, LocalDate date, int startMinute, int endMinute) {
        static TimeOffResponse from(DoctorTimeOff item) {
            return new TimeOffResponse(item.getId(), item.getDate(), item.getStartMinute(), item.getEndMinute());
        }
    }
    public record Conflict(Long id, Long patientId, Instant startsAt, Appointment.Status status) {
        static Conflict from(Appointment appointment) {
            return new Conflict(appointment.getId(), appointment.getPatient().getId(),
                    appointment.getStartsAt(), appointment.getStatus());
        }
    }
    public record Acknowledgement(@NotNull @Positive Long id, @NotNull Instant startsAt,
                                  @NotNull Appointment.Status status) { }
    public record ConfirmTimeOff(@NotNull @Valid TimeOffRequest block,
                                 @NotNull List<@NotNull @Valid Acknowledgement> acknowledged) { }

    @Transactional(readOnly = true)
    public Schedule ownSchedule(Long userId) {
        Doctor doctor = doctors.findByUserId(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return schedule(doctor.getId());
    }

    @Transactional
    public Schedule replace(Long userId, Schedule request) {
        List<Window> sorted = request.windows().stream()
                .sorted(Comparator.comparing(Window::day).thenComparing(Window::startMinute)).toList();
        Window previous = null;
        for (Window window : sorted) {
            if (window.startMinute() % 30 != 0 || window.endMinute() % 30 != 0
                    || window.startMinute() >= window.endMinute()
                    || previous != null && previous.day() == window.day() && previous.endMinute() > window.startMinute()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or overlapping availability");
            }
            previous = window;
        }
        Doctor doctor = doctors.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        availability.deleteByDoctorId(doctor.getId());
        availability.saveAll(sorted.stream()
                .map(window -> new DoctorAvailability(doctor, window.day(), window.startMinute(), window.endMinute())).toList());
        audit.record(userId, "AVAILABILITY_UPDATED", "DOCTOR", doctor.getId());
        return new Schedule(sorted);
    }

    @Transactional(readOnly = true)
    public List<TimeOffResponse> ownTimeOff(Long userId) {
        Doctor doctor = doctors.findByUserId(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return timeOff.findByDoctorIdOrderByDateAscStartMinuteAscIdAsc(doctor.getId()).stream()
                .map(TimeOffResponse::from).toList();
    }

    private void validateTimeOff(TimeOffRequest request) {
        if (request.date().getYear() < 1000 || request.date().getYear() > 9998
                || request.startMinute() % 30 != 0 || request.endMinute() % 30 != 0
                || request.startMinute() >= request.endMinute()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid time off");
        }
    }

    @Transactional(readOnly = true)
    public List<Conflict> previewTimeOff(Long userId, TimeOffRequest request) {
        validateTimeOff(request);
        Doctor doctor = doctors.findByUserId(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return conflicts(doctor.getId(), request, false).stream().map(Conflict::from).toList();
    }

    @Transactional
    public TimeOffResponse addTimeOff(Long userId, ConfirmTimeOff confirmation) {
        TimeOffRequest request = confirmation.block();
        validateTimeOff(request);
        Doctor doctor = doctors.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<Appointment> conflicts = conflicts(doctor.getId(), request, true);
        Set<Acknowledgement> actual = conflicts.stream()
                .map(a -> new Acknowledgement(a.getId(), a.getStartsAt(), a.getStatus()))
                .collect(Collectors.toSet());
        if (confirmation.acknowledged().size() != actual.size()
                || !actual.equals(Set.copyOf(confirmation.acknowledged()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Appointments changed; review time off again");
        }
        DoctorTimeOff block = timeOff.save(new DoctorTimeOff(doctor, request.date(), request.startMinute(), request.endMinute()));
        audit.record(userId, "TIME_OFF_ADDED", "DOCTOR_TIME_OFF", block.getId());
        conflicts.forEach(appointment -> notifications.send(appointment.getPatient().getId(),
                Notification.Type.APPOINTMENT_TIME_OFF_CONFLICT, appointment.getId()));
        return TimeOffResponse.from(block);
    }

    private List<Appointment> conflicts(Long doctorId, TimeOffRequest request, boolean lock) {
        Instant midnight = request.date().atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant start = midnight.plusSeconds(request.startMinute() * 60L);
        Instant end = midnight.plusSeconds(request.endMinute() * 60L);
        List<Appointment.Status> statuses = List.of(Appointment.Status.SCHEDULED, Appointment.Status.CONFIRMED);
        return lock ? appointments.findConflictsForUpdate(doctorId, start, end, Instant.now(), statuses)
                : appointments.findConflicts(doctorId, start, end, Instant.now(), statuses);
    }

    @Transactional
    public void removeTimeOff(Long userId, Long id) {
        Doctor doctor = doctors.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        DoctorTimeOff block = timeOff.findByIdAndDoctorId(id, doctor.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        timeOff.delete(block);
        audit.record(userId, "TIME_OFF_REMOVED", "DOCTOR_TIME_OFF", id);
    }

    @Transactional(readOnly = true)
    public List<Instant> availableSlots(Long doctorId, LocalDate date) {
        if (!doctors.existsById(doctorId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (date.getYear() > 9998) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date is out of range");
        if (date.isBefore(LocalDate.now(ZoneOffset.UTC))) return List.of();
        Instant start = date.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Set<Instant> booked = appointments.findByDoctorIdAndStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNot(
                doctorId, start, end, Appointment.Status.CANCELLED).stream()
                .map(Appointment::getStartsAt).collect(Collectors.toSet());
        List<DoctorTimeOff> blocks = timeOff.findByDoctorIdAndDate(doctorId, date);
        Instant now = Instant.now();
        List<Instant> result = new ArrayList<>();
        for (DoctorAvailability window : availability.findByDoctorIdAndDay(doctorId, date.getDayOfWeek())) {
            for (int minute = window.getStartMinute(); minute < window.getEndMinute(); minute += 30) {
                Instant slot = start.plusSeconds(minute * 60L);
                int slotMinute = minute;
                boolean blocked = blocks.stream().anyMatch(block -> block.getStartMinute() < slotMinute + 30
                        && block.getEndMinute() > slotMinute);
                if (slot.isAfter(now) && !booked.contains(slot) && !blocked) result.add(slot);
            }
        }
        result.sort(Comparator.naturalOrder());
        return result;
    }

    public boolean covers(Long doctorId, Instant slot) {
        var utc = slot.atOffset(ZoneOffset.UTC);
        int minute = utc.getHour() * 60 + utc.getMinute();
        return availability.findByDoctorIdAndDay(doctorId, utc.getDayOfWeek()).stream()
                .anyMatch(window -> window.getStartMinute() <= minute && minute + 30 <= window.getEndMinute())
                && !timeOff.existsByDoctorIdAndDateAndStartMinuteLessThanAndEndMinuteGreaterThan(
                        doctorId, utc.toLocalDate(), minute + 30, minute);
    }

    private Schedule schedule(Long doctorId) {
        return new Schedule(availability.findByDoctorId(doctorId).stream().map(Window::from)
                .sorted(Comparator.comparing(Window::day).thenComparing(Window::startMinute)).toList());
    }
}
