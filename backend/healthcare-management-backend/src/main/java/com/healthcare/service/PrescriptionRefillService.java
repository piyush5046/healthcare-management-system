package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.Notification;
import com.healthcare.entity.Prescription;
import com.healthcare.entity.PrescriptionRefillRequest;
import com.healthcare.entity.PrescriptionRefillRequest.Status;
import com.healthcare.repository.PrescriptionRefillRequestRepository;
import com.healthcare.repository.PrescriptionRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PrescriptionRefillService {
    private static final int PATIENT_PRESCRIPTION_LIMIT = 100;
    private static final int DOCTOR_QUEUE_LIMIT = 100;

    public record RefillRequestResponse(Long id, Status status, String patientNote, String doctorNote,
                                        Instant requestedAt, Instant reviewedAt) { }

    public record PatientPrescription(Long prescriptionId, Long appointmentId, String doctorName,
                                      String medication, String dosage, String instructions,
                                      boolean canRequestRefill, List<RefillRequestResponse> refillRequests) { }

    public record DoctorRefillRequest(Long id, Long prescriptionId, Long appointmentId, Long patientId,
                                      String medication, String dosage, String instructions,
                                      String patientNote, Instant requestedAt) { }

    private final PrescriptionRepository prescriptions;
    private final PrescriptionRefillRequestRepository requests;
    private final AuditService audit;
    private final NotificationService notifications;

    public PrescriptionRefillService(PrescriptionRepository prescriptions,
                                     PrescriptionRefillRequestRepository requests,
                                     AuditService audit, NotificationService notifications) {
        this.prescriptions = prescriptions;
        this.requests = requests;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<PatientPrescription> patientPrescriptions(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_PRESCRIPTIONS_READ", "USER_ACCOUNT", patientId);
        List<Prescription> patientPrescriptions = prescriptions.findForPatient(
                patientId, PageRequest.of(0, PATIENT_PRESCRIPTION_LIMIT));
        if (patientPrescriptions.isEmpty()) return List.of();

        List<Long> prescriptionIds = patientPrescriptions.stream().map(Prescription::getId).toList();
        Map<Long, List<RefillRequestResponse>> requestsByPrescription =
                requests.findForPrescriptions(prescriptionIds).stream()
                        .collect(Collectors.groupingBy(request -> request.getPrescription().getId(),
                                Collectors.mapping(PrescriptionRefillService::response, Collectors.toList())));

        return patientPrescriptions.stream().map(prescription -> {
            List<RefillRequestResponse> refillHistory =
                    requestsByPrescription.getOrDefault(prescription.getId(), List.of());
            boolean pending = refillHistory.stream().anyMatch(request -> request.status() == Status.PENDING);
            return new PatientPrescription(prescription.getId(), prescription.getAppointment().getId(),
                    prescription.getAppointment().getDoctor().getName(), prescription.getMedication(),
                    prescription.getDosage(), prescription.getInstructions(),
                    prescription.getAppointment().getStatus()
                            == Appointment.Status.COMPLETED && !pending,
                    refillHistory);
        }).toList();
    }

    @Transactional
    public RefillRequestResponse requestRefill(Long prescriptionId, String patientNote, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        Prescription prescription = prescriptions.findByIdForUpdate(prescriptionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!prescription.getAppointment().getPatient().getId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (prescription.getAppointment().getStatus() != Appointment.Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Refill requests are available only for prescriptions from completed visits");
        }
        if (requests.existsByPrescriptionIdAndStatus(prescriptionId, Status.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A refill request is already awaiting review");
        }

        String cleanNote = patientNote == null || patientNote.isBlank() ? null : patientNote.trim();
        PrescriptionRefillRequest request = requests.save(new PrescriptionRefillRequest(
                prescription, cleanNote, Instant.now().truncatedTo(ChronoUnit.MICROS)));
        audit.record(patientId, "PRESCRIPTION_REFILL_REQUESTED", "PRESCRIPTION_REFILL_REQUEST", request.getId());
        notifications.send(prescription.getAppointment().getDoctor().getUser().getId(),
                Notification.Type.PRESCRIPTION_REFILL_REQUESTED, request.getId());
        return response(request);
    }

    @Transactional
    public List<DoctorRefillRequest> doctorQueue(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        audit.record(doctorUserId, "DOCTOR_REFILL_REQUESTS_READ", "USER_ACCOUNT", doctorUserId);
        return requests.findForDoctor(doctorUserId, Status.PENDING, PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .stream()
                .map(request -> {
                    Prescription prescription = request.getPrescription();
                    return new DoctorRefillRequest(request.getId(), prescription.getId(),
                            prescription.getAppointment().getId(),
                            prescription.getAppointment().getPatient().getId(), prescription.getMedication(),
                            prescription.getDosage(), prescription.getInstructions(), request.getPatientNote(),
                            request.getRequestedAt());
                })
                .toList();
    }

    @Transactional
    public RefillRequestResponse review(Long requestId, Status decision, String doctorNote, Authentication auth) {
        if (decision != Status.APPROVED && decision != Status.DECLINED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose APPROVED or DECLINED");
        }
        Long doctorUserId = (Long) auth.getPrincipal();
        PrescriptionRefillRequest request = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Prescription prescription = request.getPrescription();
        if (!prescription.getAppointment().getDoctor().getUser().getId().equals(doctorUserId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (request.getStatus() != Status.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This refill request has already been reviewed");
        }

        String cleanNote = doctorNote == null || doctorNote.isBlank() ? null : doctorNote.trim();
        request.review(decision, cleanNote, Instant.now().truncatedTo(ChronoUnit.MICROS));
        String action = decision == Status.APPROVED
                ? "PRESCRIPTION_REFILL_APPROVED" : "PRESCRIPTION_REFILL_DECLINED";
        audit.record(doctorUserId, action, "PRESCRIPTION_REFILL_REQUEST", request.getId());
        Notification.Type notificationType = decision == Status.APPROVED
                ? Notification.Type.PRESCRIPTION_REFILL_APPROVED
                : Notification.Type.PRESCRIPTION_REFILL_DECLINED;
        notifications.send(prescription.getAppointment().getPatient().getId(), notificationType, request.getId());
        return response(request);
    }

    private static RefillRequestResponse response(PrescriptionRefillRequest request) {
        return new RefillRequestResponse(request.getId(), request.getStatus(), request.getPatientNote(),
                request.getDoctorNote(), request.getRequestedAt(), request.getReviewedAt());
    }
}
