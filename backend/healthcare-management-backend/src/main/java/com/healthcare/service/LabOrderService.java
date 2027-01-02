package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.LabOrder;
import com.healthcare.entity.Notification;
import com.healthcare.repository.LabOrderRepository;
import com.healthcare.repository.LabResultFollowUpRequestRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LabOrderService {
    public record LabOrderResponse(Long id, Long appointmentId, String testName, String instructions,
                                   String result, Instant orderedAt, Instant resultedAt,
                                   Instant patientReviewedAt,
                                   List<LabResultFollowUpService.FollowUpRequestResponse> followUpRequests) {
        static LabOrderResponse from(LabOrder order,
                                     List<LabResultFollowUpService.FollowUpRequestResponse> followUpRequests) {
            return new LabOrderResponse(order.getId(), order.getAppointment().getId(), order.getTestName(),
                    order.getInstructions(), order.getResult(), order.getOrderedAt(), order.getResultedAt(),
                    order.getPatientReviewedAt(), followUpRequests);
        }

        static LabOrderResponse from(LabOrder order) {
            return from(order, List.of());
        }
    }
    public record LabResultReviewResponse(Long orderId, Instant reviewedAt) { }

    private final AppointmentAccess access;
    private final LabOrderRepository orders;
    private final LabResultFollowUpRequestRepository followUpRequests;
    private final AuditService audit;
    private final NotificationService notifications;

    public LabOrderService(AppointmentAccess access, LabOrderRepository orders,
                           LabResultFollowUpRequestRepository followUpRequests,
                           AuditService audit, NotificationService notifications) {
        this.access = access;
        this.orders = orders;
        this.followUpRequests = followUpRequests;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional
    public List<LabOrderResponse> list(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "LAB_ORDERS_READ", "APPOINTMENT", appointmentId);
        List<LabOrder> appointmentOrders = orders.findByAppointmentIdOrderByOrderedAtDescIdDesc(appointmentId);
        if (appointmentOrders.isEmpty()) {
            return List.of();
        }
        Map<Long, List<LabResultFollowUpService.FollowUpRequestResponse>> requestsByOrder =
                followUpRequests.findByLabOrderIdInOrderByRequestedAtDescIdDesc(
                                appointmentOrders.stream().map(LabOrder::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(request -> request.getLabOrder().getId(),
                                Collectors.mapping(LabResultFollowUpService.FollowUpRequestResponse::from,
                                        Collectors.toList())));
        return appointmentOrders.stream()
                .map(order -> LabOrderResponse.from(order,
                        requestsByOrder.getOrDefault(order.getId(), List.of())))
                .toList();
    }

    @Transactional
    public LabOrderResponse create(Long appointmentId, String testName, String instructions,
                                   Authentication auth) {
        var appointment = access.forDoctorWrite(appointmentId, auth);
        LabOrder order = orders.save(new LabOrder(appointment, testName.trim(),
                instructions == null ? null : instructions.trim()));
        audit.record((Long) auth.getPrincipal(), "LAB_ORDER_CREATED", "APPOINTMENT", appointmentId);
        return LabOrderResponse.from(order);
    }

    @Transactional
    public LabOrderResponse publishResult(Long appointmentId, Long orderId, String result,
                                          Authentication auth) {
        var appointment = access.forDoctorWrite(appointmentId, auth);
        LabOrder order = orders.findByIdAndAppointmentIdForUpdate(orderId, appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String cleanResult = result.trim();
        if (order.resultMatches(cleanResult)) {
            return LabOrderResponse.from(order);
        }

        boolean wasPublished = order.hasResult();
        order.publishResult(cleanResult);
        LabOrder saved = orders.save(order);
        audit.record((Long) auth.getPrincipal(),
                wasPublished ? "LAB_RESULT_UPDATED" : "LAB_RESULT_PUBLISHED",
                "APPOINTMENT", appointmentId);
        notifications.send(appointment.getPatient().getId(),
                Notification.Type.LAB_RESULT_AVAILABLE, appointmentId);
        return LabOrderResponse.from(saved);
    }

    @Transactional
    public LabResultReviewResponse markResultReviewed(Long appointmentId, Long orderId, Authentication auth) {
        access.forPatientWrite(appointmentId, auth);
        LabOrder order = orders.findByIdAndAppointmentIdForUpdate(orderId, appointmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.hasResult()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The lab result has not been published");
        }
        if (order.markReviewed()) {
            audit.record((Long) auth.getPrincipal(), "LAB_RESULT_REVIEWED", "APPOINTMENT", appointmentId);
        }
        return new LabResultReviewResponse(order.getId(), order.getPatientReviewedAt());
    }
}
