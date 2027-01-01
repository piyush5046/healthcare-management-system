package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.FollowUpTask;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.FollowUpTaskRepository;
import com.healthcare.repository.LabOrderRepository;
import com.healthcare.repository.VisitSummaryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
    private static final int DOCTOR_QUEUE_LIMIT = 50;

    public record UpcomingAppointment(Long id, Long doctorId, String doctorName,
                                      Instant startsAt, Appointment.Status status) { }

    public record RecentLabResult(Long id, Long appointmentId, String testName,
                                  String result, Instant resultedAt) { }

    public record RecentVisitSummary(Long appointmentId, String summary, String followUpInstructions,
                                     LocalDate followUpDate, Instant updatedAt) { }

    public record PatientCareOverview(List<UpcomingAppointment> upcomingAppointments,
                                      List<RecentLabResult> recentResults,
                                      List<RecentVisitSummary> recentSummaries,
                                      List<FollowUpTaskService.FollowUpTaskResponse> openTasks) { }

    public record DoctorFollowUpTask(Long id, Long appointmentId, Long patientId, String title,
                                     String description, LocalDate dueDate, FollowUpTask.Status status,
                                     boolean overdue) { }

    private final AppointmentRepository appointments;
    private final LabOrderRepository labOrders;
    private final VisitSummaryRepository visitSummaries;
    private final FollowUpTaskRepository followUpTasks;
    private final AuditService audit;

    public CareOverviewService(AppointmentRepository appointments, LabOrderRepository labOrders,
                               VisitSummaryRepository visitSummaries, FollowUpTaskRepository followUpTasks,
                               AuditService audit) {
        this.appointments = appointments;
        this.labOrders = labOrders;
        this.visitSummaries = visitSummaries;
        this.followUpTasks = followUpTasks;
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
        List<FollowUpTaskService.FollowUpTaskResponse> tasks = followUpTasks.findActiveForPatient(patientId,
                        List.of(FollowUpTask.Status.OPEN, FollowUpTask.Status.NEEDS_HELP),
                        PageRequest.of(0, PATIENT_TASK_LIMIT))
                .stream()
                .map(FollowUpTaskService.FollowUpTaskResponse::from)
                .toList();
        return new PatientCareOverview(upcoming, results, summaries, tasks);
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
}
