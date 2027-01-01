package com.healthcare.service;

import com.healthcare.entity.AuditEvent;
import com.healthcare.entity.AppointmentReschedule;
import com.healthcare.entity.UserAccount;
import com.healthcare.repository.AppointmentRescheduleRepository;
import com.healthcare.repository.AppointmentRescheduleRequestRepository;
import com.healthcare.repository.AuditEventRepository;
import com.healthcare.repository.UserAccountRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentActivityService {
    private static final Set<String> APPOINTMENT_ACTIONS = Set.of(
            "APPOINTMENT_BOOKED", "APPOINTMENT_CONFIRMED", "APPOINTMENT_CHECKED_IN", "APPOINTMENT_IN_PROGRESS",
            "APPOINTMENT_CANCELLED", "APPOINTMENT_COMPLETED", "APPOINTMENT_NO_SHOW",
            "VISIT_SUMMARY_CREATED", "VISIT_SUMMARY_UPDATED", "LAB_ORDER_CREATED",
            "LAB_RESULT_PUBLISHED", "LAB_RESULT_UPDATED", "FOLLOW_UP_TASK_CREATED",
            "FOLLOW_UP_TASK_COMPLETED", "FOLLOW_UP_TASK_HELP_REQUESTED", "FOLLOW_UP_TASK_REOPENED");
    private static final Set<String> REQUEST_ACTIONS = Set.of(
            "RESCHEDULE_REQUESTED", "RESCHEDULE_REQUEST_ACCEPTED", "RESCHEDULE_REQUEST_DECLINED",
            "RESCHEDULE_REQUEST_WITHDRAWN", "RESCHEDULE_REQUEST_CLOSED");

    public record ActivityResponse(String id, String action, Long actorId, String actorRole, Instant createdAt,
                                   Instant previousStartsAt, Instant newStartsAt) { }

    private final AppointmentAccess access;
    private final AuditEventRepository auditEvents;
    private final AuditService audit;
    private final AppointmentRescheduleRepository reschedules;
    private final AppointmentRescheduleRequestRepository requests;
    private final UserAccountRepository users;

    public AppointmentActivityService(AppointmentAccess access, AuditEventRepository auditEvents, AuditService audit,
                                      AppointmentRescheduleRepository reschedules,
                                      AppointmentRescheduleRequestRepository requests,
                                      UserAccountRepository users) {
        this.access = access;
        this.auditEvents = auditEvents;
        this.audit = audit;
        this.reschedules = reschedules;
        this.requests = requests;
        this.users = users;
    }

    @Transactional
    public List<ActivityResponse> list(Long appointmentId, Authentication auth) {
        access.forParticipant(appointmentId, auth);
        audit.record((Long) auth.getPrincipal(), "APPOINTMENT_ACTIVITY_READ", "APPOINTMENT", appointmentId);
        List<AuditEvent> appointmentEvents = auditEvents.findByResourceTypeAndResourceIdOrderByIdAsc(
                "APPOINTMENT", appointmentId).stream()
                .filter(event -> APPOINTMENT_ACTIONS.contains(event.getAction()))
                .toList();
        List<AppointmentReschedule> changes = reschedules.findByAppointmentIdOrderByIdAsc(appointmentId);
        List<Long> requestIds = requests.findByAppointmentIdOrderByIdDesc(appointmentId).stream()
                .map(request -> request.getId()).toList();
        List<AuditEvent> requestEvents = requestIds.isEmpty() ? List.of()
                : auditEvents.findByResourceTypeAndResourceIdInOrderByIdAsc("APPOINTMENT_RESCHEDULE_REQUEST", requestIds)
                .stream().filter(event -> REQUEST_ACTIONS.contains(event.getAction())).toList();

        List<PendingActivity> pending = new ArrayList<>();
        for (AuditEvent event : appointmentEvents) {
            pending.add(new PendingActivity("audit-" + event.getId(), event.getAction(), event.getActorId(),
                    event.getCreatedAt(), null, null));
        }
        for (AppointmentReschedule change : changes) {
            pending.add(new PendingActivity("reschedule-" + change.getId(), "APPOINTMENT_RESCHEDULED",
                    change.getActorId(), change.getChangedAt(), change.getPreviousStartsAt(),
                    change.getNewStartsAt()));
        }
        for (AuditEvent event : requestEvents) {
            pending.add(new PendingActivity("request-audit-" + event.getId(), event.getAction(), event.getActorId(),
                    event.getCreatedAt(), null, null));
        }
        if (pending.isEmpty()) return List.of();

        List<Long> actorIds = pending.stream().map(PendingActivity::actorId).distinct().toList();
        Iterable<UserAccount> actors = users.findAllById(actorIds);
        Map<Long, String> roles = StreamSupport.stream(actors.spliterator(), false)
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getRole));
        return pending.stream()
                .sorted(Comparator.comparing(PendingActivity::createdAt).thenComparing(PendingActivity::id))
                .map(item -> new ActivityResponse(item.id(), item.action(), item.actorId(),
                        roles.get(item.actorId()), item.createdAt(), item.previousStartsAt(), item.newStartsAt()))
                .toList();
    }

    private record PendingActivity(String id, String action, Long actorId, Instant createdAt,
                                   Instant previousStartsAt, Instant newStartsAt) { }
}
