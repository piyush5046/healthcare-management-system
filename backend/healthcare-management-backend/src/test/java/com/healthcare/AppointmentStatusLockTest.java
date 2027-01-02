package com.healthcare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Doctor;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.AppointmentRescheduleRepository;
import com.healthcare.repository.AppointmentRescheduleRequestRepository;
import com.healthcare.repository.DoctorRepository;
import com.healthcare.repository.ReferralRepository;
import com.healthcare.repository.UserAccountRepository;
import com.healthcare.service.AppointmentAccess;
import com.healthcare.service.AppointmentEmailService;
import com.healthcare.service.AppointmentService;
import com.healthcare.service.AppointmentWaitlistService;
import com.healthcare.service.AuditService;
import com.healthcare.service.AvailabilityService;
import com.healthcare.service.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class AppointmentStatusLockTest {
    @Test
    void appointmentListRecordsTheActorAndAppointmentForEachSuccessfulRead() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        AuditService audit = mock(AuditService.class);
        UserAccount patient = mock(UserAccount.class);
        Doctor doctor = mock(Doctor.class);
        Appointment appointment = mock(Appointment.class);
        when(patient.getId()).thenReturn(1L);
        when(doctor.getId()).thenReturn(3L);
        when(appointment.getId()).thenReturn(9L);
        when(appointment.getPatient()).thenReturn(patient);
        when(appointment.getDoctor()).thenReturn(doctor);
        when(appointment.getStartsAt()).thenReturn(Instant.parse("2030-01-01T10:00:00Z"));
        when(appointment.getStatus()).thenReturn(Appointment.Status.SCHEDULED);
        when(appointments.findByPatientId(1L)).thenReturn(List.of(appointment));
        var auth = new UsernamePasswordAuthenticationToken(1L, null,
                List.of(new SimpleGrantedAuthority("ROLE_PATIENT")));
        AppointmentService service = new AppointmentService(appointments,
                mock(AppointmentRescheduleRepository.class), mock(AppointmentRescheduleRequestRepository.class),
                mock(AppointmentAccess.class), mock(DoctorRepository.class), mock(ReferralRepository.class),
                mock(UserAccountRepository.class),
                audit, mock(NotificationService.class), mock(AppointmentEmailService.class),
                mock(AvailabilityService.class), mock(AppointmentWaitlistService.class),
                mock(PlatformTransactionManager.class));

        assertEquals(1, service.list(auth).size());
        verify(audit).record(1L, "APPOINTMENT_READ", "APPOINTMENT", 9L);
    }

    @Test
    void cancellationLocksDoctorBeforeAppointmentForBothParticipants() {
        for (String role : List.of("PATIENT", "DOCTOR")) {
            AppointmentRepository appointments = mock(AppointmentRepository.class);
            DoctorRepository doctors = mock(DoctorRepository.class);
            AppointmentRescheduleRequestRepository requests = mock(AppointmentRescheduleRequestRepository.class);
            AppointmentWaitlistService waitlist = mock(AppointmentWaitlistService.class);
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
            when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
            AppointmentService service = new AppointmentService(appointments, mock(AppointmentRescheduleRepository.class),
                    requests, mock(AppointmentAccess.class), doctors, mock(ReferralRepository.class),
                    mock(UserAccountRepository.class),
                    mock(AuditService.class), mock(NotificationService.class), mock(AppointmentEmailService.class),
                    mock(AvailabilityService.class),
                    waitlist, transactions);

            UserAccount patient = mock(UserAccount.class);
            UserAccount doctorUser = mock(UserAccount.class);
            Doctor doctor = mock(Doctor.class);
            when(patient.getId()).thenReturn(1L);
            when(doctorUser.getId()).thenReturn(2L);
            when(doctor.getId()).thenReturn(3L);
            when(doctor.getUser()).thenReturn(doctorUser);
            Instant startsAt = Instant.now().plusSeconds(3600);
            Appointment appointment = new Appointment(patient, doctor, startsAt);
            when(appointments.findDoctorIdForPatient(4L, 1L)).thenReturn(Optional.of(3L));
            when(appointments.findDoctorIdForDoctor(4L, 2L)).thenReturn(Optional.of(3L));
            when(doctors.findByIdForUpdate(3L)).thenReturn(Optional.of(doctor));
            when(appointments.findByIdForUpdate(4L)).thenReturn(Optional.of(appointment));
            var auth = new UsernamePasswordAuthenticationToken(role.equals("PATIENT") ? 1L : 2L, null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));

            assertEquals(Appointment.Status.CANCELLED, service.changeStatus(4L, Appointment.Status.CANCELLED, auth).status());
            var locks = inOrder(doctors, appointments);
            locks.verify(doctors).findByIdForUpdate(3L);
            locks.verify(appointments).findByIdForUpdate(4L);
            verify(waitlist).notifySlotAvailable(3L, startsAt);
        }
    }
}
