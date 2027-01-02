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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
    public record FhirBundleEntry(String fullUrl, Map<String, Object> resource) { }
    public record FhirBundle(String resourceType, String id, String type, Instant timestamp,
                             List<FhirBundleEntry> entry) { }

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
    public FhirBundle exportFhirBundle(Authentication auth) {
        Long patientId = (Long) auth.getPrincipal();
        audit.record(patientId, "PATIENT_HEALTH_TIMELINE_EXPORTED_FHIR",
                "PATIENT_HEALTH_TIMELINE", patientId);
        return fhirBundleFor(patientId);
    }

    public FhirBundle exportFhirBundleForShare(Long patientId, Set<Category> categories,
                                               LocalDate fromDate, LocalDate throughDate) {
        List<TimelineEntry> filteredEntries = timelineFor(patientId).stream()
                .filter(entry -> categories.contains(entry.category()))
                .filter(entry -> {
                    LocalDate occurredOn = entry.occurredAt().atZone(ZoneOffset.UTC).toLocalDate();
                    return (fromDate == null || !occurredOn.isBefore(fromDate))
                            && (throughDate == null || !occurredOn.isAfter(throughDate));
                })
                .toList();
        return fhirBundleFor(patientId, filteredEntries);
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
                    event.getPatientStatus().name(), null));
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

    private FhirBundle fhirBundleFor(Long patientId) {
        return fhirBundleFor(patientId, timelineFor(patientId));
    }

    private FhirBundle fhirBundleFor(Long patientId, List<TimelineEntry> timeline) {
        List<FhirBundleEntry> bundleEntries = new ArrayList<>();
        String patientResourceId = "patient-" + patientId;
        String patientReference = fullUrl("Patient", patientResourceId);
        addResource(bundleEntries, "Patient", patientResourceId, object(
                "active", true,
                "identifier", List.of(object(
                        "system", "https://careline.demo/fhir/identifiers/patient",
                        "value", patientId.toString()))));

        Map<Long, String> appointmentReferences = new HashMap<>();
        Map<Long, String> encounterReferences = new HashMap<>();
        timeline.stream().filter(entry -> entry.category() == Category.APPOINTMENT).forEach(entry -> {
            Long appointmentId = entry.appointmentId();
            if (appointmentReferences.containsKey(appointmentId)) return;
            String appointmentResourceId = "appointment-" + appointmentId;
            String appointmentReference = fullUrl("Appointment", appointmentResourceId);
            appointmentReferences.put(appointmentId, appointmentReference);
            addResource(bundleEntries, "Appointment", appointmentResourceId, object(
                    "status", appointmentStatus(entry.status()),
                    "start", entry.occurredAt().toString(),
                    "description", entry.title(),
                    "participant", List.of(object(
                            "actor", reference(patientReference),
                            "status", "accepted"))));

            if (!List.of("CANCELLED", "NO_SHOW").contains(entry.status())) {
                String encounterResourceId = "encounter-" + appointmentId;
                String encounterReference = fullUrl("Encounter", encounterResourceId);
                encounterReferences.put(appointmentId, encounterReference);
                addResource(bundleEntries, "Encounter", encounterResourceId, object(
                        "status", encounterStatus(entry.status()),
                        "class", object("coding", List.of(object(
                                "system", "http://terminology.hl7.org/CodeSystem/v3-ActCode",
                                "code", "AMB",
                                "display", "ambulatory"))),
                        "subject", reference(patientReference),
                        "appointment", List.of(reference(appointmentReference)),
                                "period", object("start", entry.occurredAt().toString())));
            }
        });

        timeline.stream().filter(entry -> entry.category() != Category.APPOINTMENT).forEach(entry -> {
            String resourceId = fhirResourceId(entry.id());
            String encounterReference = encounterReferences.get(entry.appointmentId());
            String resourceType = switch (entry.category()) {
                case VISIT_SUMMARY -> "DocumentReference";
                case LAB_RESULT -> "DiagnosticReport";
                case MEDICATION_RECONCILIATION -> "MedicationStatement";
                case REFERRAL, PREVENTIVE_CARE -> "ServiceRequest";
                case FOLLOW_UP_TASK -> "Task";
                case APPOINTMENT -> throw new IllegalStateException("Appointment entries are exported separately");
            };
            Map<String, Object> resource = switch (entry.category()) {
                case VISIT_SUMMARY -> documentReference(entry, patientReference, encounterReference);
                case LAB_RESULT -> diagnosticReport(entry, patientReference, encounterReference);
                case MEDICATION_RECONCILIATION -> medicationStatement(entry, patientReference,
                        encounterReference);
                case REFERRAL, PREVENTIVE_CARE -> serviceRequest(entry, patientReference, encounterReference);
                case FOLLOW_UP_TASK -> task(entry, patientReference, encounterReference);
                case APPOINTMENT -> throw new IllegalStateException("Appointment entries are exported separately");
            };
            addResource(bundleEntries, resourceType, resourceId, resource);
        });
        return new FhirBundle("Bundle", UUID.randomUUID().toString(), "collection", Instant.now(), bundleEntries);
    }

    private Map<String, Object> documentReference(TimelineEntry entry, String patientReference,
                                                   String encounterReference) {
        Map<String, Object> resource = object(
                "status", "current",
                "type", textConcept(entry.title()),
                "subject", reference(patientReference),
                "date", entry.occurredAt().toString(),
                "content", List.of(object("attachment", object(
                        "contentType", "text/plain",
                        "title", entry.title(),
                        "data", Base64.getEncoder().encodeToString(
                                valueOrEmpty(entry.detail()).getBytes(StandardCharsets.UTF_8))))));
        if (encounterReference != null) {
            resource.put("context", object("encounter", List.of(reference(encounterReference))));
        }
        return resource;
    }

    private Map<String, Object> diagnosticReport(TimelineEntry entry, String patientReference,
                                                  String encounterReference) {
        Map<String, Object> resource = object(
                "status", "final",
                "code", textConcept(removePrefix(entry.title(), "Lab result · ")),
                "subject", reference(patientReference),
                "effectiveDateTime", entry.occurredAt().toString(),
                "issued", entry.occurredAt().toString(),
                "conclusion", List.of(valueOrEmpty(entry.detail())));
        if (encounterReference != null) resource.put("encounter", reference(encounterReference));
        return resource;
    }

    private Map<String, Object> medicationStatement(TimelineEntry entry, String patientReference,
                                                    String encounterReference) {
        Map<String, Object> resource = object(
                "status", medicationStatementStatus(entry.status()),
                "medicationCodeableConcept", textConcept(
                        removePrefix(entry.title(), "Medication reconciliation · ")),
                "subject", reference(patientReference),
                "effectiveDateTime", entry.occurredAt().toString(),
                "dateAsserted", entry.occurredAt().toString(),
                "informationSource", reference(patientReference),
                "note", List.of(object("text", valueOrEmpty(entry.detail()))));
        if (encounterReference != null) resource.put("context", reference(encounterReference));
        return resource;
    }

    private Map<String, Object> serviceRequest(TimelineEntry entry, String patientReference,
                                                String encounterReference) {
        boolean referral = entry.category() == Category.REFERRAL;
        String requestStatus = switch (entry.status()) {
            case "COMPLETED" -> "completed";
            case "DECLINED" -> "revoked";
            default -> "active";
        };
        Map<String, Object> resource = object(
                "status", requestStatus,
                "intent", referral ? "order" : "plan",
                "code", textConcept(referral
                        ? removePrefix(entry.title(), "Specialist referral · ") : entry.title()),
                "subject", reference(patientReference),
                "authoredOn", entry.occurredAt().toString());
        if (entry.detail() != null && !entry.detail().isBlank()) {
            resource.put("reasonCode", List.of(textConcept(entry.detail())));
        }
        if (entry.dueDate() != null) resource.put("occurrenceDateTime", entry.dueDate().toString());
        if (encounterReference != null) resource.put("encounter", reference(encounterReference));
        return resource;
    }

    private Map<String, Object> task(TimelineEntry entry, String patientReference,
                                     String encounterReference) {
        Map<String, Object> resource = object(
                "status", switch (entry.status()) {
                    case "COMPLETED" -> "completed";
                    case "NEEDS_HELP" -> "on-hold";
                    default -> "requested";
                },
                "intent", "order",
                "code", textConcept(entry.title()),
                "for", reference(patientReference),
                "description", valueOrEmpty(entry.detail()));
        if ("NEEDS_HELP".equals(entry.status())) {
            resource.put("statusReason", textConcept("Patient requested clinician help"));
        }
        if (entry.dueDate() != null) {
            resource.put("executionPeriod", object("end", entry.dueDate().atTime(LocalTime.of(23, 59, 59))
                    .toInstant(ZoneOffset.UTC).toString()));
        }
        if (encounterReference != null) resource.put("encounter", reference(encounterReference));
        return resource;
    }

    private static String medicationStatementStatus(String status) {
        return switch (status) {
            case "TAKING" -> "active";
            case "STOPPED" -> "stopped";
            default -> "unknown";
        };
    }

    private static String appointmentStatus(String status) {
        return switch (status) {
            case "IN_PROGRESS" -> "checked-in";
            case "COMPLETED" -> "fulfilled";
            case "CANCELLED" -> "cancelled";
            case "NO_SHOW" -> "noshow";
            default -> "booked";
        };
    }

    private static String encounterStatus(String status) {
        return switch (status) {
            case "IN_PROGRESS" -> "in-progress";
            case "COMPLETED" -> "completed";
            case "CANCELLED" -> "cancelled";
            case "NO_SHOW" -> "discontinued";
            default -> "planned";
        };
    }

    private static void addResource(List<FhirBundleEntry> entries, String resourceType,
                                    String resourceId, Map<String, Object> fields) {
        Map<String, Object> resource = resourceWithType(resourceType, fields);
        resource.put("id", resourceId);
        entries.add(new FhirBundleEntry(fullUrl(resourceType, resourceId), resource));
    }

    private static Map<String, Object> resourceWithType(String resourceType, Map<String, Object> fields) {
        Map<String, Object> resource = new LinkedHashMap<>(fields);
        resource.put("resourceType", resourceType);
        return resource;
    }

    private static Map<String, Object> object(Object... values) {
        Map<String, Object> object = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            object.put((String) values[index], values[index + 1]);
        }
        return object;
    }

    private static Map<String, Object> textConcept(String text) {
        return object("text", valueOrEmpty(text));
    }

    private static Map<String, Object> reference(String reference) {
        return object("reference", reference);
    }

    private static String fullUrl(String resourceType, String resourceId) {
        return "urn:uuid:" + UUID.nameUUIDFromBytes(
                (resourceType + "/" + resourceId).getBytes(StandardCharsets.UTF_8));
    }

    private static String fhirResourceId(String timelineId) {
        return timelineId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.-]", "-");
    }

    private static String removePrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }
}
