package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.repository.AppointmentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentAccess {
    private final AppointmentRepository appointments;

    public AppointmentAccess(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    public Appointment forDoctorWrite(Long id, Authentication auth) {
        Appointment appointment = appointments.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!appointment.getDoctor().getUser().getId().equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (appointment.getStatus() != Appointment.Status.CONFIRMED
                && appointment.getStatus() != Appointment.Status.IN_PROGRESS
                && appointment.getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Appointment must be confirmed, in progress, or completed");
        }
        return appointment;
    }

    public Appointment forParticipant(Long id, Authentication auth) {
        Appointment appointment = appointments.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long userId = (Long) auth.getPrincipal();
        boolean patient = hasRole(auth, "PATIENT") && appointment.getPatient().getId().equals(userId);
        boolean doctor = hasRole(auth, "DOCTOR") && appointment.getDoctor().getUser().getId().equals(userId);
        if (!patient && !doctor) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return appointment;
    }

    public Appointment forPatientWrite(Long id, Authentication auth) {
        Appointment appointment = appointments.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!hasRole(auth, "PATIENT") || !appointment.getPatient().getId().equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return appointment;
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
