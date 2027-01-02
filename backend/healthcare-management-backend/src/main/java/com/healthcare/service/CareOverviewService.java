package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.FollowUpTask;
import com.healthcare.entity.LabResultFollowUpRequest;
import com.healthcare.entity.MedicationReconciliationEvent;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.FollowUpTaskRepository;
import com.healthcare.repository.LabOrderRepository;
import com.healthcare.repository.LabResultFollowUpRequestRepository;
import com.healthcare.repository.MedicationReconciliationEventRepository;
import com.healthcare.repository.PreventiveCareItemRepository;
import com.healthcare.repository.ReferralRepository;
import com.healthcare.repository.VisitSummaryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CareOverviewService {
    private static final int UPCOMING_APPOINTMENT_LIMIT = 5;
    private static final int RECENT_RESULT_LIMIT = 5;
    private static final int RECENT_SUMMARY_LIMIT = 5;
    private static final int PATIENT_TASK_LIMIT = 10;
    private static final int ACTION_SOURCE_LIMIT = 100;
    private static final int DOCTOR_QUEUE_LIMIT = 50;

    public record UpcomingAppointment(Long id, Long doctorId, String doctorName,
                                      Instant startsAt, Appointment.Status status) { }

    public record RecentLabResult(Long id, Long appointmentId, String testName,
                                  String result, Instant resultedAt) { }

    public record RecentVisitSummary(Long appointmentId, String summary, String followUpInstructions,
                                     LocalDate followUpDate, Instant updatedAt) { }

    public enum ActionCategory {
        FOLLOW_UP_TASK, LAB_RESULT_QUESTION, MEDICATION_RECONCILIATION, PREVENTIVE_CARE, SPECIALIST_REFERRAL
    }

    public enum ActionState { ACTION_REQUIRED, WAITING_FOR_CLINICIAN, SCHEDULED }
    public enum ActionOwner { PATIENT, CLINICIAN }

    public record CareAction(String id, ActionCategory category, Long sourceId, Long appointmentId,
                             Long patientId, String title, String detail, LocalDate dueDate,
                             Instant createdAt, ActionState state, ActionOwner owner,
                             String ownerName, boolean overdue) { }

    public record PatientCareOverview(List<UpcomingAppointment> upcomingAppointments,
                                      List<RecentLabResult> recentResults,
                                      List<RecentVisitSummary> recentSummaries,
                                      List<FollowUpTaskService.FollowUpTaskResponse> openTasks,
                                      List<CareAction> actionItems) { }

    public record DoctorFollowUpTask(Long id, Long appointmentId, Long patientId, String title,
                                     String description, LocalDate dueDate, FollowUpTask.Status status,
                                     boolean overdue) { }

    private final AppointmentRepository appointments;
    private final LabOrderRepository labOrders;
    private final VisitSummaryRepository visitSummaries;
    private final FollowUpTaskRepository followUpTasks;
    private final LabResultFollowUpRequestRepository labFollowUps;
    private final MedicationReconciliationEventRepository medicationReconciliations;
    private final PreventiveCareItemRepository preventiveCare;
    private final ReferralRepository referrals;
    private final AuditService audit;

    public CareOverviewService(AppointmentRepository appointments, LabOrderRepository labOrders,
                               VisitSummaryRepository visitSummaries, FollowUpTaskRepository followUpTasks,
                               LabResultFollowUpRequestRepository labFollowUps,
                               MedicationReconciliationEventRepository medicationReconciliations,
                               PreventiveCareItemRepository preventiveCare, ReferralRepository referrals,
                               AuditService audit) {
        this.appointments = appointments;
        this.labOrders = labOrders;
        this.visitSummaries = visitSummaries;
        this.followUpTasks = followUpTasks;
        this.labFollowUps = labFollowUps;
        this.medicationReconciliations = medicationReconciliations;
        this.preventiveCare = preventiveCare;
        this.referrals = referrals;
        this.audit = audit;
    }

    @Transactional
    public PatientCareOverview patientOverview(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_CARE_OVERVIEW_READ", "USER_ACCOUNT", patientId);
        Instant now = Instant.now();
        List<UpcomingAppointment> upcoming = appointments.findUpcomingForPatient(patientId, now,
                        List.of(Appointment.Status.SCHEDULED, Appointment.Status.CONFIRMED),
                        PageRequest.of(0, UPCOMING_APPOINTMENT_LIMIT))
                .stream()
                .map(appointment -> new UpcomingAppointment(appointment.getId(), appointment.getDoctor().getId(),
                        appointment.getDoctor().getName(), appointment.getStartsAt(), appointment.getStatus()))
                .toList();
        List<RecentLabResult> results = labOrders.findRecentResultsForPatient(
                        patientId, PageRequest.of(0, RECENT_RESULT_LIMIT))
                .stream()
                .map(order -> new RecentLabResult(order.getId(), order.getAppointment().getId(),
                        order.getTestName(), order.getResult(), order.getResultedAt()))
                .toList();
        List<RecentVisitSummary> summaries = visitSummaries.findRecentForPatient(
                        patientId, PageRequest.of(0, RECENT_SUMMARY_LIMIT))
                .stream()
                .map(summary -> new RecentVisitSummary(summary.getAppointment().getId(), summary.getSummary(),
                        summary.getFollowUpInstructions(), summary.getFollowUpDate(), summary.getUpdatedAt()))
                .toList();
        List<FollowUpTask> activeTasks = followUpTasks.findActiveForPatient(patientId,
                        List.of(FollowUpTask.Status.OPEN, FollowUpTask.Status.NEEDS_HELP),
                        PageRequest.of(0, ACTION_SOURCE_LIMIT));
        List<FollowUpTaskService.FollowUpTaskResponse> tasks = activeTasks.stream()
                .limit(PATIENT_TASK_LIMIT)
                .map(FollowUpTaskService.FollowUpTaskResponse::from).toList();
        return new PatientCareOverview(upcoming, results, summaries, tasks,
                patientActionItems(patientId, activeTasks, LocalDate.now(ZoneOffset.UTC)));
    }

    @Transactional
    public List<DoctorFollowUpTask> doctorQueue(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        audit.record(doctorUserId, "DOCTOR_FOLLOW_UP_TASK_QUEUE_READ", "USER_ACCOUNT", doctorUserId);
        return followUpTasks.findDoctorQueue(doctorUserId, FollowUpTask.Status.NEEDS_HELP,
                        FollowUpTask.Status.OPEN, today, PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .stream()
                .map(task -> new DoctorFollowUpTask(task.getId(), task.getAppointment().getId(),
                        task.getAppointment().getPatient().getId(), task.getTitle(), task.getDescription(),
                        task.getDueDate(), task.getStatus(),
                        task.getStatus() == FollowUpTask.Status.OPEN && task.getDueDate().isBefore(today)))
                .toList();
    }

    @Transactional
    public List<CareAction> doctorActionPlan(Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        audit.record(doctorUserId, "DOCTOR_CARE_ACTION_PLAN_READ", "USER_ACCOUNT", doctorUserId);
        List<CareAction> actions = new ArrayList<>();
        followUpTasks.findDoctorQueue(doctorUserId, FollowUpTask.Status.NEEDS_HELP,
                        FollowUpTask.Status.OPEN, today, PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .forEach(task -> {
                    Appointment appointment = task.getAppointment();
                    String detail = task.getStatus() == FollowUpTask.Status.NEEDS_HELP
                            ? "Patient requested help." : task.getDescription();
                    actions.add(action(ActionCategory.FOLLOW_UP_TASK, task.getId(), appointment.getId(),
                            appointment.getPatient().getId(), task.getTitle(), detail, task.getDueDate(),
                            task.getCreatedAt(), ActionState.ACTION_REQUIRED, ActionOwner.CLINICIAN,
                            "You", today));
                });
        labFollowUps.findPendingForDoctor(doctorUserId, LabResultFollowUpRequest.Status.PENDING,
                        PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .forEach(request -> {
                    Appointment appointment = request.getLabOrder().getAppointment();
                    actions.add(action(ActionCategory.LAB_RESULT_QUESTION, request.getId(), appointment.getId(),
                            appointment.getPatient().getId(),
                            "Lab result question · " + request.getLabOrder().getTestName(),
                            request.getPatientMessage(), null, request.getRequestedAt(),
                            ActionState.ACTION_REQUIRED, ActionOwner.CLINICIAN, "You", today));
                });
        medicationReconciliations.findPendingReviewForDoctor(doctorUserId, PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .forEach(event -> {
                    Appointment appointment = event.getPrescription().getAppointment();
                    actions.add(action(ActionCategory.MEDICATION_RECONCILIATION, event.getId(),
                            appointment.getId(), appointment.getPatient().getId(),
                            "Medication status review · " + event.getPrescription().getMedication(),
                            event.getPatientNote(), null, event.getReportedAt(),
                            ActionState.ACTION_REQUIRED, ActionOwner.CLINICIAN, "You", today));
                });
        referrals.findForDoctorQueue(doctorUserId, List.of(com.healthcare.entity.Referral.Status.REQUESTED),
                        PageRequest.of(0, DOCTOR_QUEUE_LIMIT))
                .forEach(referral -> actions.add(action(ActionCategory.SPECIALIST_REFERRAL, referral.getId(),
                        referral.getAppointment().getId(), referral.getAppointment().getPatient().getId(),
                        "Referral review · " + referral.getReceivingDoctor().getSpecialization(),
                        referral.getReason(), null, referral.getCreatedAt(),
                        ActionState.ACTION_REQUIRED, ActionOwner.CLINICIAN, "You", today)));
        return prioritize(actions);
    }

    private List<CareAction> patientActionItems(Long patientId, List<FollowUpTask> activeTasks, LocalDate today) {
        List<CareAction> actions = new ArrayList<>();
        activeTasks.forEach(task -> {
            Appointment appointment = task.getAppointment();
            boolean needsHelp = task.getStatus() == FollowUpTask.Status.NEEDS_HELP;
            actions.add(action(ActionCategory.FOLLOW_UP_TASK, task.getId(), appointment.getId(), patientId,
                    task.getTitle(), needsHelp ? "Your clinician has been asked for help." : task.getDescription(),
                    task.getDueDate(), task.getCreatedAt(),
                    needsHelp ? ActionState.WAITING_FOR_CLINICIAN : ActionState.ACTION_REQUIRED,
                    needsHelp ? ActionOwner.CLINICIAN : ActionOwner.PATIENT,
                    needsHelp ? appointment.getDoctor().getName() : "You", today));
        });
        labFollowUps.findPendingForPatient(patientId, LabResultFollowUpRequest.Status.PENDING,
                        PageRequest.of(0, ACTION_SOURCE_LIMIT))
                .forEach(request -> {
                    Appointment appointment = request.getLabOrder().getAppointment();
                    actions.add(action(ActionCategory.LAB_RESULT_QUESTION, request.getId(), appointment.getId(),
                            patientId, "Lab result question · " + request.getLabOrder().getTestName(),
                            request.getPatientMessage(), null, request.getRequestedAt(),
                            ActionState.WAITING_FOR_CLINICIAN, ActionOwner.CLINICIAN,
                            appointment.getDoctor().getName(), today));
                });
        medicationReconciliations.findActionableForPatient(patientId,
                        MedicationReconciliationEvent.ClinicianDecision.FOLLOW_UP_REQUIRED,
                        PageRequest.of(0, ACTION_SOURCE_LIMIT))
                .forEach(event -> {
                    Appointment appointment = event.getPrescription().getAppointment();
                    boolean followUpRequired = event.getClinicianDecision()
                            == MedicationReconciliationEvent.ClinicianDecision.FOLLOW_UP_REQUIRED;
                    actions.add(action(ActionCategory.MEDICATION_RECONCILIATION, event.getId(),
                            appointment.getId(), patientId,
                            "Medication status · " + event.getPrescription().getMedication(),
                            followUpRequired ? event.getClinicianNote() : event.getPatientNote(),
                            null, event.getReportedAt(),
                            followUpRequired ? ActionState.ACTION_REQUIRED : ActionState.WAITING_FOR_CLINICIAN,
                            followUpRequired ? ActionOwner.PATIENT : ActionOwner.CLINICIAN,
                            followUpRequired ? "You" : appointment.getDoctor().getName(), today));
                });
        preventiveCare.findActionableForPatient(patientId,
                        List.of(com.healthcare.entity.PreventiveCareItem.Status.DUE,
                                com.healthcare.entity.PreventiveCareItem.Status.SCHEDULED),
                        PageRequest.of(0, ACTION_SOURCE_LIMIT))
                .forEach(item -> {
                    Appointment appointment = item.getAppointment();
                    boolean scheduled = item.getStatus()
                            == com.healthcare.entity.PreventiveCareItem.Status.SCHEDULED;
                    actions.add(action(ActionCategory.PREVENTIVE_CARE, item.getId(), appointment.getId(),
                            patientId, item.getTitle(), item.getCategory().name(), item.getDueDate(),
                            item.getCreatedAt(), scheduled ? ActionState.SCHEDULED : ActionState.ACTION_REQUIRED,
                            scheduled ? ActionOwner.CLINICIAN : ActionOwner.PATIENT,
                            scheduled ? appointment.getDoctor().getName() : "You", today));
                });
        referrals.findActionableForPatient(patientId,
                        List.of(com.healthcare.entity.Referral.Status.REQUESTED,
                                com.healthcare.entity.Referral.Status.ACCEPTED,
                                com.healthcare.entity.Referral.Status.SCHEDULED),
                        PageRequest.of(0, ACTION_SOURCE_LIMIT))
                .forEach(referral -> {
                    boolean accepted = referral.getStatus() == com.healthcare.entity.Referral.Status.ACCEPTED;
                    boolean scheduled = referral.getStatus() == com.healthcare.entity.Referral.Status.SCHEDULED;
                    LocalDate dueDate = scheduled && referral.getScheduledAt() != null
                            ? LocalDate.ofInstant(referral.getScheduledAt(), ZoneOffset.UTC) : null;
                    actions.add(action(ActionCategory.SPECIALIST_REFERRAL, referral.getId(),
                            referral.getAppointment().getId(), patientId,
                            "Specialist referral · " + referral.getReceivingDoctor().getName(),
                            referral.getReason(), dueDate, referral.getCreatedAt(),
                            accepted ? ActionState.ACTION_REQUIRED
                                    : scheduled ? ActionState.SCHEDULED : ActionState.WAITING_FOR_CLINICIAN,
                            accepted ? ActionOwner.PATIENT : ActionOwner.CLINICIAN,
                            accepted ? "You" : referral.getReceivingDoctor().getName(), today));
                });
        return prioritize(actions);
    }

    private CareAction action(ActionCategory category, Long sourceId, Long appointmentId, Long patientId,
                              String title, String detail, LocalDate dueDate, Instant createdAt,
                              ActionState state, ActionOwner owner, String ownerName, LocalDate today) {
        boolean overdue = state == ActionState.ACTION_REQUIRED && dueDate != null && dueDate.isBefore(today);
        return new CareAction(category.name() + "-" + sourceId, category, sourceId, appointmentId,
                patientId, title, detail, dueDate, createdAt, state, owner, ownerName, overdue);
    }

    private List<CareAction> prioritize(List<CareAction> actions) {
        return actions.stream()
                .sorted(Comparator.comparing(CareAction::overdue).reversed()
                        .thenComparingInt(item -> statePriority(item.state()))
                        .thenComparing(CareAction::dueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(CareAction::createdAt)
                        .thenComparing(CareAction::id))
                .limit(ACTION_SOURCE_LIMIT)
                .toList();
    }

    private int statePriority(ActionState state) {
        return switch (state) {
            case ACTION_REQUIRED -> 0;
            case WAITING_FOR_CLINICIAN -> 1;
            case SCHEDULED -> 2;
        };
    }
}
