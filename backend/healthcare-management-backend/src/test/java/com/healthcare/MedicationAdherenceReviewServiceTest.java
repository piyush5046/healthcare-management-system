package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.MedicationDoseEvent;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Prescription;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.MedicationDoseEventRepository;
import com.healthcare.repository.PrescriptionRepository;
import com.healthcare.service.AuditService;
import com.healthcare.service.MedicationAdherenceService;
import com.healthcare.service.NotificationService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class MedicationAdherenceReviewServiceTest {
    @Mock MedicationDoseEventRepository events;
    @Mock PrescriptionRepository prescriptions;
    @Mock AuditService audit;
    @Mock NotificationService notifications;
    @Mock Authentication auth;

    MedicationDoseEvent event;
    Prescription prescription;
    Appointment appointment;
    Doctor doctor;
    UserAccount doctorUser;
    MedicationAdherenceService service;

    @BeforeEach
    void setUp() {
        event = mock(MedicationDoseEvent.class);
        prescription = mock(Prescription.class);
        appointment = mock(Appointment.class);
        doctor = mock(Doctor.class);
        doctorUser = mock(UserAccount.class);
        service = new MedicationAdherenceService(events, prescriptions, audit, notifications);
        when(auth.getPrincipal()).thenReturn(30L);
        when(events.findByIdForUpdate(7L)).thenReturn(Optional.of(event));
        when(event.getPrescription()).thenReturn(prescription);
        when(prescription.getAppointment()).thenReturn(appointment);
        when(appointment.getDoctor()).thenReturn(doctor);
        when(doctor.getUser()).thenReturn(doctorUser);
        when(doctorUser.getId()).thenReturn(30L);
    }

    @Test
    void assignedDoctorCanReviewOnceAndNotifyThePatient() {
        Instant reviewedAt = Instant.parse("2027-01-01T11:00:00Z");
        UserAccount patient = mock(UserAccount.class);
        when(event.getId()).thenReturn(7L);
        when(event.getLoggedAt()).thenReturn(Instant.parse("2027-01-01T10:00:00Z"));
        when(event.getStatus()).thenReturn(MedicationDoseEvent.Status.MISSED);
        when(event.getReviewedAt()).thenReturn(null, reviewedAt);
        when(event.getReviewNote()).thenReturn("Please contact the clinic.");
        when(prescription.getId()).thenReturn(8L);
        when(prescription.getMedication()).thenReturn("Synthetic medication");
        when(prescription.getDosage()).thenReturn("Synthetic dosage");
        when(appointment.getId()).thenReturn(9L);
        when(appointment.getPatient()).thenReturn(patient);
        when(patient.getId()).thenReturn(20L);

        MedicationAdherenceService.DoseResponse response =
                service.review(7L, "  Please contact the clinic.  ", auth);

        assertEquals(reviewedAt, response.reviewedAt());
        assertEquals("Please contact the clinic.", response.reviewNote());
        verify(event).review(eq("Please contact the clinic."), any(Instant.class));
        verify(audit).record(30L, "MEDICATION_DOSE_REVIEWED", "MEDICATION_DOSE_EVENT", 7L);
        verify(notifications).send(20L, Notification.Type.MEDICATION_DOSE_REVIEWED, 7L);
    }

    @Test
    void anotherDoctorCannotReviewTheReport() {
        when(doctorUser.getId()).thenReturn(31L);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.review(7L, "Please contact the clinic.", auth));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(event, never()).review(any(), any());
        verify(notifications, never()).send(any(), any(), any());
    }

    @Test
    void reviewedReportCannotBeReviewedAgain() {
        when(event.getReviewedAt()).thenReturn(Instant.parse("2027-01-01T11:00:00Z"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.review(7L, "Please contact the clinic.", auth));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(event, never()).review(any(), any());
        verify(notifications, never()).send(any(), any(), any());
    }
}
