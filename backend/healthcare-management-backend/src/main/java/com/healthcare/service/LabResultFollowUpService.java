package com.healthcare.service;

import com.healthcare.entity.LabOrder;
import com.healthcare.entity.LabResultFollowUpRequest;
import com.healthcare.entity.Notification;
import com.healthcare.repository.LabOrderRepository;
import com.healthcare.repository.LabResultFollowUpRequestRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LabResultFollowUpService {
    public record FollowUpRequestResponse(Long id, String patientMessage, String doctorResponse,
                                          LabResultFollowUpRequest.Status status,
                                          Instant requestedAt, Instant respondedAt) {
        public static FollowUpRequestResponse from(LabResultFollowUpRequest request) {
            return new FollowUpRequestResponse(request.getId(), request.getPatientMessage(),
                    request.getDoctorResponse(), request.getStatus(),
                    request.getRequestedAt(), request.getRespondedAt());
        }
    }

    public record DoctorQueueItem(Long id, Long appointmentId, Long labOrderId, Long patientId,
                                  String testName, String result, Instant resultedAt,
                                  String patientMessage, Instant requestedAt) {
        static DoctorQueueItem from(LabResultFollowUpRequest request) {
            LabOrder order = request.getLabOrder();
            return new DoctorQueueItem(request.getId(), order.getAppointment().getId(), order.getId(),
                    order.getAppointment().getPatient().getId(), order.getTestName(), order.getResult(),
                    order.getResultedAt(), request.getPatientMessage(), request.getRequestedAt());
        }
    }

    private final AppointmentAccess access;
    private final LabOrderRepository labOrders;
    private final LabResultFollowUpRequestRepository requests;
    private final AuditService audit;
    private final NotificationService notifications;

    public LabResultFollowUpService(AppointmentAccess access, LabOrderRepository labOrders,
                                    LabResultFollowUpRequestRepository requests, AuditService audit,
                                    NotificationService notifications) {
        this.access = access;
        this.labOrders = labOrders;
        this.requests = requests;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public FollowUpRequestResponse request(Long appointmentId, Long orderId, String patientMessage,
                                           Authentication auth) {
        var appointment = access.forPatientWrite(appointmentId, auth);
        LabOrder order = labOrders.findByIdAndAppointmentIdForUpdate(orderId, appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.hasResult()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The lab result has not been published");
        }
        if (requests.existsByLabOrderIdAndStatus(orderId, LabResultFollowUpRequest.Status.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A follow-up request is already pending");
        }
        String cleanMessage = patientMessage == null || patientMessage.isBlank() ? null : patientMessage.trim();
        LabResultFollowUpRequest saved = requests.save(new LabResultFollowUpRequest(order, cleanMessage));
        audit.record((Long) auth.getPrincipal(), "LAB_RESULT_FOLLOW_UP_REQUESTED",
                "APPOINTMENT", appointmentId);
        notifications.send(appointment.getDoctor().getUser().getId(),
                Notification.Type.LAB_RESULT_FOLLOW_UP_REQUESTED, appointmentId);
        return FollowUpRequestResponse.from(saved);
    }

    @Transactional
    public List<DoctorQueueItem> doctorQueue(Authentication auth) {
        List<LabResultFollowUpRequest> pending = requests.findPendingForDoctor(
                (Long) auth.getPrincipal(), LabResultFollowUpRequest.Status.PENDING,
                PageRequest.of(0, 100));
        for (LabResultFollowUpRequest request : pending) {
            audit.record((Long) auth.getPrincipal(), "LAB_RESULT_FOLLOW_UP_READ",
                    "APPOINTMENT", request.getLabOrder().getAppointment().getId());
        }
        return pending.stream().map(DoctorQueueItem::from).toList();
    }

    @Transactional
    public FollowUpRequestResponse respond(Long requestId, String response, Authentication auth) {
        LabResultFollowUpRequest request = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var appointment = request.getLabOrder().getAppointment();
        if (!appointment.getDoctor().getUser().getId().equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (request.getStatus() != LabResultFollowUpRequest.Status.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The follow-up request has already been answered");
        }
        request.respond(response.trim());
        audit.record((Long) auth.getPrincipal(), "LAB_RESULT_FOLLOW_UP_RESPONDED",
                "APPOINTMENT", appointment.getId());
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.LAB_RESULT_FOLLOW_UP_RESPONDED, appointment.getId());
        return FollowUpRequestResponse.from(request);
    }
}
