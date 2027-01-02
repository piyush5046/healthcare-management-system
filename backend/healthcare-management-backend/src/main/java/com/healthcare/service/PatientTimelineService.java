package com.healthcare.service;

import com.healthcare.entity.Appointment;
import com.healthcare.entity.FollowUpTask;
import com.healthcare.entity.LabOrder;
import com.healthcare.entity.MedicationReconciliationEvent;
import com.healthcare.entity.PreventiveCareItem;
import com.healthcare.entity.Referral;
import com.healthcare.entity.VisitSummary;
import com.healthcare.repository.AppointmentRepository;
import com.healthcare.repository.FollowUpTaskRepository;
import com.healthcare.repository.LabOrderRepository;
import com.healthcare.repository.MedicationReconciliationEventRepository;
import com.healthcare.repository.PreventiveCareItemRepository;
import com.healthcare.repository.ReferralRepository;
import com.healthcare.repository.VisitSummaryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatientTimelineService {
    private static final int TIMELINE_SOURCE_LIMIT = 100;

    public enum Category {
        APPOINTMENT, VISIT_SUMMARY, LAB_RESULT, MEDICATION_RECONCILIATION,
        REFERRAL, PREVENTIVE_CARE, FOLLOW_UP_TASK
    }

    public enum ExportFormat { CSV, PRINT }

    public record TimelineEntry(String id, Category category, Instant occurredAt, Long appointmentId,
                                String title, String detail, String status, LocalDate dueDate) { }

    private final AppointmentRepository appointments;
    private final VisitSummaryRepository visitSummaries;
    private final LabOrderRepository labOrders;
    private final MedicationReconciliationEventRepository medicationEvents;
    private final ReferralRepository referrals;
    private final PreventiveCareItemRepository preventiveCare;
    private final FollowUpTaskRepository followUpTasks;
    private final PatientMedicalHistoryAccessService access;
    private final AuditService audit;

    public PatientTimelineService(AppointmentRepository appointments, VisitSummaryRepository visitSummaries,
                                  LabOrderRepository labOrders,
                                  MedicationReconciliationEventRepository medicationEvents,
                                  ReferralRepository referrals, PreventiveCareItemRepository preventiveCare,
                                  FollowUpTaskRepository followUpTasks, PatientMedicalHistoryAccessService access,
                                  AuditService audit) {
        this.appointments = appointments;
        this.visitSummaries = visitSummaries;
        this.labOrders = labOrders;
        this.medicationEvents = medicationEvents;
        this.referrals = referrals;
        this.preventiveCare = preventiveCare;
        this.followUpTasks = followUpTasks;
        this.access = access;
        this.audit = audit;
    }

    @Transactional
    public List<TimelineEntry> patientTimeline(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_HEALTH_TIMELINE_READ", "PATIENT_HEALTH_TIMELINE", patientId);
        return timelineFor(patientId);
    }

    @Transactional
    public List<TimelineEntry> exportPatientTimeline(ExportFormat format, Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_HEALTH_TIMELINE_EXPORTED_" + format.name(),
                "PATIENT_HEALTH_TIMELINE", patientId);
        return timelineFor(patientId);
    }

    @Transactional
    public List<TimelineEntry> sharedPatientTimeline(Long patientId, Authentication auth) {
        Long doctorUserId = (Long) auth.getPrincipal();
        access.requireActiveGrant(patientId, doctorUserId);
        audit.record(doctorUserId, "SHARED_PATIENT_HEALTH_TIMELINE_READ",
                "PATIENT_HEALTH_TIMELINE", patientId);
        return timelineFor(patientId);
    }

    private List<TimelineEntry> timelineFor(Long patientId) {
        PageRequest sourcePage = PageRequest.of(0, TIMELINE_SOURCE_LIMIT);
        List<TimelineEntry> entries = new ArrayList<>();

        appointments.findTimelineForPatient(patientId, sourcePage).forEach(appointment ->
                entries.add(new TimelineEntry("APPOINTMENT-" + appointment.getId(), Category.APPOINTMENT,
                        appointment.getStartsAt(), appointment.getId(),
                        "Appointment with " + appointment.getDoctor().getName(), null,
                        appointment.getStatus().name(), null)));
        visitSummaries.findTimelineForPatient(patientId, sourcePage).forEach(summary -> {
            Appointment appointment = summary.getAppointment();
            String detail = summary.getFollowUpInstructions().isBlank() ? summary.getSummary()
                    : summary.getSummary() + "\n\nFollow-up: " + summary.getFollowUpInstructions();
            entries.add(new TimelineEntry("VISIT_SUMMARY-" + appointment.getId(), Category.VISIT_SUMMARY,
                    summary.getUpdatedAt(), appointment.getId(), "Visit summary", detail, "SHARED",
                    summary.getFollowUpDate()));
        });
        labOrders.findTimelineResultsForPatient(patientId, sourcePage).forEach(order ->
                entries.add(new TimelineEntry("LAB_RESULT-" + order.getId(), Category.LAB_RESULT,
                        order.getResultedAt(), order.getAppointment().getId(),
                        "Lab result · " + order.getTestName(), order.getResult(),
                        order.getPatientReviewedAt() == null ? "UNREVIEWED" : "REVIEWED", null)));
        medicationEvents.findTimelineForPatient(patientId, sourcePage).forEach(event -> {
            String detail = "Patient reported: " + event.getPatientStatus().name();
            if (event.getPatientNote() != null && !event.getPatientNote().isBlank()) {
                detail += "\n" + event.getPatientNote();
            }
            if (event.getClinicianDecision() != null) {
                detail += "\nClinician review: " + event.getClinicianDecision().name();
            }
            if (event.getClinicianNote() != null && !event.getClinicianNote().isBlank()) {
                detail += "\n" + event.getClinicianNote();
            }
            entries.add(new TimelineEntry("MEDICATION_RECONCILIATION-" + event.getId(),
                    Category.MEDICATION_RECONCILIATION, event.getReportedAt(),
                    event.getPrescription().getAppointment().getId(),
                    "Medication reconciliation · " + event.getPrescription().getMedication(), detail,
                    event.getClinicianDecision() == null ? "AWAITING_REVIEW" : event.getClinicianDecision().name(),
                    null));
        });
        referrals.findTimelineForPatient(patientId, sourcePage).forEach(referral ->
                entries.add(new TimelineEntry("REFERRAL-" + referral.getId(), Category.REFERRAL,
                        referral.getUpdatedAt(), referral.getAppointment().getId(),
                        "Specialist referral · " + referral.getReceivingDoctor().getSpecialization(),
                        referral.getOutcomeSummary() == null ? referral.getReason()
                                : referral.getReason() + "\nOutcome: " + referral.getOutcomeSummary(),
                        referral.getStatus().name(), null)));
        preventiveCare.findTimelineForPatient(patientId, sourcePage).forEach(item ->
                entries.add(new TimelineEntry("PREVENTIVE_CARE-" + item.getId(), Category.PREVENTIVE_CARE,
                        item.getUpdatedAt(), item.getAppointment().getId(), item.getTitle(),
                        item.getCategory().name(), item.getStatus().name(), item.getDueDate())));
        followUpTasks.findTimelineForPatient(patientId, sourcePage).forEach(task ->
                entries.add(new TimelineEntry("FOLLOW_UP_TASK-" + task.getId(), Category.FOLLOW_UP_TASK,
                        task.getCompletedAt() == null ? task.getUpdatedAt() : task.getCompletedAt(),
                        task.getAppointment().getId(), task.getTitle(), task.getDescription(),
                        task.getStatus().name(), task.getDueDate())));

        return entries.stream()
                .sorted(Comparator.comparing(TimelineEntry::occurredAt).reversed()
                        .thenComparing(TimelineEntry::id))
                .toList();
    }
}
