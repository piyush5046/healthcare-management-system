package com.healthcare.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "allergy_reconciliation_events")
public class AllergyReconciliationEvent {
    public enum ReportType { MISSING, CORRECTION, UNSURE }
    public enum ClinicianDecision { CONFIRMED, NOT_CONFIRMED, FOLLOW_UP_REQUIRED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private UserAccount patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false, updatable = false)
    private Doctor doctor;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "report_type", nullable = false, length = 12, updatable = false)
    private ReportType reportType;

    @Column(nullable = false, length = 200, updatable = false)
    private String allergen;

    @Column(name = "patient_details", length = 500, updatable = false)
    private String patientDetails;

    @Column(name = "allergies_at_report", length = 2000, updatable = false)
    private String allergiesAtReport;

    @Column(name = "reported_at", nullable = false, updatable = false)
    private Instant reportedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "clinician_decision", length = 20)
    private ClinicianDecision clinicianDecision;

    @Column(name = "clinician_note", length = 500)
    private String clinicianNote;

    @Column(name = "clinician_confirmed_allergies", length = 2000)
    private String clinicianConfirmedAllergies;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected AllergyReconciliationEvent() { }

    public AllergyReconciliationEvent(UserAccount patient, Doctor doctor, ReportType reportType, String allergen,
                                      String patientDetails, String allergiesAtReport, Instant reportedAt) {
        this.patient = patient;
        this.doctor = doctor;
        this.reportType = reportType;
        this.allergen = allergen;
        this.patientDetails = patientDetails;
        this.allergiesAtReport = allergiesAtReport;
        this.reportedAt = reportedAt;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public Doctor getDoctor() { return doctor; }
    public ReportType getReportType() { return reportType; }
    public String getAllergen() { return allergen; }
    public String getPatientDetails() { return patientDetails; }
    public String getAllergiesAtReport() { return allergiesAtReport; }
    public Instant getReportedAt() { return reportedAt; }
    public ClinicianDecision getClinicianDecision() { return clinicianDecision; }
    public String getClinicianNote() { return clinicianNote; }
    public String getClinicianConfirmedAllergies() { return clinicianConfirmedAllergies; }
    public Instant getReviewedAt() { return reviewedAt; }

    public void review(ClinicianDecision decision, String note, String confirmedAllergies, Instant reviewedAt) {
        this.clinicianDecision = decision;
        this.clinicianNote = note;
        this.clinicianConfirmedAllergies = confirmedAllergies;
        this.reviewedAt = reviewedAt;
    }
}
