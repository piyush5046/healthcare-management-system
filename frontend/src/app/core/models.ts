export type Role = 'PATIENT' | 'DOCTOR' | 'ADMIN';
export type AppointmentStatus = 'SCHEDULED' | 'CONFIRMED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export interface Account { id: number; email: string; role: Role; emailVerified: boolean }
export interface Credentials { email: string; password: string }
export interface TokenResponse { accessToken: string; tokenType: string; expiresIn: number }
export interface Doctor {
  id: number;
  name: string;
  specialization: string;
  timezone: string;
  averageRating?: number;
  reviewCount?: number;
}
export interface DoctorInvitation {
  doctorId: number;
  name: string;
  email: string;
  sentAt: string;
  expiresAt: string;
  status: 'PENDING' | 'EXPIRED' | 'REVOKED';
  deliveryStatus: 'QUEUED' | 'SENT' | 'FAILED' | 'UNKNOWN';
  deliveryAttempts: number;
  lastAttemptAt: string | null;
  nextAttemptAt: string | null;
  deliveryError: 'SMTP_ERROR' | 'KEY_ERROR' | 'EXPIRED' | 'INTERRUPTED' | null;
}
export interface DoctorReview { id: number; rating: number; comment: string | null; createdAt: string }
export interface PublicDoctorReview extends DoctorReview {
  doctorResponse: string | null;
  doctorResponseAt: string | null;
}
export interface DoctorReviewForDoctor extends PublicDoctorReview { hidden: boolean }
export interface ModerationReview {
  id: number;
  appointmentId: number;
  doctorName: string;
  rating: number;
  comment: string | null;
  createdAt: string;
  hidden: boolean;
}
export type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';
export interface AvailabilityWindow { day: DayOfWeek; startMinute: number; endMinute: number }
export interface AvailabilitySchedule { timezone: string; windows: AvailabilityWindow[] }
export interface DoctorTimeOff { id: number; date: string; startMinute: number; endMinute: number }
export interface TimeOffBlock { date: string; startMinute: number; endMinute: number }
export interface TimeOffConflict {
  id: number;
  patientId: number;
  startsAt: string;
  status: 'SCHEDULED' | 'CONFIRMED' | 'IN_PROGRESS';
}
export interface PatientProfile { id: number; name: string; phone: string | null }
export interface PatientMedicalHistory { allergies: string | null; conditions: string | null }
export interface AllergyReconciliationReport {
  id: number;
  patientId: number;
  doctorId: number;
  doctorName: string;
  reportType: 'MISSING' | 'CORRECTION' | 'UNSURE';
  allergen: string;
  patientDetails: string | null;
  allergiesAtReport: string | null;
  reportedAt: string;
  clinicianDecision: 'CONFIRMED' | 'NOT_CONFIRMED' | 'FOLLOW_UP_REQUIRED' | null;
  clinicianNote: string | null;
  clinicianConfirmedAllergies: string | null;
  reviewedAt: string | null;
}
export interface PatientMedicalHistoryAccessGrant {
  id: number;
  doctorId: number;
  doctorName: string;
  grantedAt: string;
  expiresAt: string;
  revokedAt: string | null;
  status: 'ACTIVE' | 'EXPIRED' | 'REVOKED';
}

export interface PatientAccessActivityPage {
  content: Array<{
    id: number;
    doctorId: number;
    doctorName: string;
    type: 'MEDICAL_HISTORY' | 'TIMELINE';
    accessedAt: string;
  }>;
  page: number;
  totalPages: number;
  totalElements: number;
}
export interface SharedPatientMedicalHistoryGrant {
  patientId: number;
  grantedAt: string;
  expiresAt: string;
}
export interface Appointment {
  id: number;
  patientId: number;
  doctorId: number;
  startsAt: string;
  status: AppointmentStatus;
  checkedInAt?: string | null;
}
export type ReferralStatus = 'REQUESTED' | 'ACCEPTED' | 'DECLINED' | 'SCHEDULED' | 'COMPLETED';
export interface Referral {
  id: number;
  sourceAppointmentId: number;
  patientId: number;
  referringDoctorId: number;
  referringDoctorName: string;
  receivingDoctorId: number;
  receivingDoctorName: string;
  receivingSpecialization: string;
  reason: string;
  status: ReferralStatus;
  createdAt: string;
  updatedAt: string;
  specialistAppointmentId: number | null;
  scheduledAt: string | null;
  completedAt: string | null;
  outcomeSummary: string | null;
}
export type PreventiveCareCategory = 'SCREENING' | 'VACCINATION' | 'OTHER';
export type PreventiveCareStatus = 'DUE' | 'SCHEDULED' | 'COMPLETED' | 'DECLINED';
export interface PreventiveCareItem {
  id: number;
  appointmentId: number;
  patientId: number;
  doctorName: string;
  category: PreventiveCareCategory;
  title: string;
  dueDate: string;
  status: PreventiveCareStatus;
  createdAt: string;
  updatedAt: string;
}
export interface AppointmentWaitlistEntry {
  id: number;
  doctorId: number;
  doctorName: string;
  startsAt: string;
  status: 'WAITING' | 'NOTIFIED' | 'OFFERED' | 'BOOKED' | 'EXPIRED' | 'CLOSED' | 'WITHDRAWN';
  createdAt: string;
  notifiedAt: string | null;
  offerExpiresAt: string | null;
}
export interface RescheduleHistory {
  id: number;
  actorId: number;
  actorRole: Role;
  previousStartsAt: string;
  newStartsAt: string;
  changedAt: string;
}
export interface AppointmentActivity {
  id: string;
  action: string;
  actorId: number;
  actorRole: Role;
  createdAt: string;
  previousStartsAt: string | null;
  newStartsAt: string | null;
}
export interface RescheduleRequest {
  id: number;
  appointmentId: number;
  proposedStartsAt: string;
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'WITHDRAWN' | 'CLOSED';
  requestedAt: string;
  resolvedAt: string | null;
}
export interface Note { id: number; content: string; createdAt: string }
export type LabResultFollowUpStatus = 'PENDING' | 'RESPONDED';
export interface LabResultFollowUpRequest {
  id: number;
  patientMessage: string | null;
  doctorResponse: string | null;
  status: LabResultFollowUpStatus;
  requestedAt: string;
  respondedAt: string | null;
}
export interface LabOrder {
  id: number;
  appointmentId: number;
  testName: string;
  instructions: string | null;
  result: string | null;
  orderedAt: string;
  resultedAt: string | null;
  patientReviewedAt: string | null;
  followUpRequests: LabResultFollowUpRequest[];
}
export interface DoctorLabResultFollowUp {
  id: number;
  appointmentId: number;
  labOrderId: number;
  patientId: number;
  testName: string;
  result: string;
  resultedAt: string;
  patientMessage: string | null;
  requestedAt: string;
}
export type FollowUpTaskStatus = 'OPEN' | 'COMPLETED' | 'NEEDS_HELP';
export interface FollowUpTask {
  id: number;
  appointmentId: number;
  title: string;
  description: string | null;
  dueDate: string;
  status: FollowUpTaskStatus;
  createdAt: string;
  updatedAt: string;
  completedAt: string | null;
}
export interface UpcomingCareAppointment {
  id: number;
  doctorId: number;
  doctorName: string;
  startsAt: string;
  status: AppointmentStatus;
}
export interface RecentLabResult {
  id: number;
  appointmentId: number;
  testName: string;
  result: string;
  resultedAt: string;
}
export interface RecentVisitSummary {
  appointmentId: number;
  summary: string;
  followUpInstructions: string;
  followUpDate: string | null;
  updatedAt: string;
}
export type CareActionCategory = 'FOLLOW_UP_TASK' | 'LAB_RESULT_QUESTION' |
  'MEDICATION_RECONCILIATION' | 'PREVENTIVE_CARE' | 'SPECIALIST_REFERRAL';
export type CareActionState = 'ACTION_REQUIRED' | 'WAITING_FOR_CLINICIAN' | 'SCHEDULED';
export type CareActionOwner = 'PATIENT' | 'CLINICIAN';
export interface CareAction {
  id: string;
  category: CareActionCategory;
  sourceId: number;
  appointmentId: number;
  patientId: number;
  title: string;
  detail: string | null;
  dueDate: string | null;
  createdAt: string;
  state: CareActionState;
  owner: CareActionOwner;
  ownerName: string;
  overdue: boolean;
}
export type TimelineCategory = 'APPOINTMENT' | 'VISIT_SUMMARY' | 'LAB_RESULT' |
  'MEDICATION_RECONCILIATION' | 'REFERRAL' | 'PREVENTIVE_CARE' | 'FOLLOW_UP_TASK';
export interface PatientTimelineEntry {
  id: string;
  category: TimelineCategory;
  occurredAt: string;
  appointmentId: number;
  title: string;
  detail: string | null;
  status: string;
  dueDate: string | null;
}
export interface FhirBundle {
  resourceType: 'Bundle';
  id: string;
  type: 'collection';
  timestamp: string;
  entry: Array<{ fullUrl: string; resource: Record<string, unknown> }>;
}
export interface PatientFhirShare {
  id: number;
  token: string | null;
  categories: TimelineCategory[];
  recipientEmail: string;
  fromDate: string | null;
  throughDate: string | null;
  createdAt: string;
  expiresAt: string;
  revokedAt: string | null;
  status: 'ACTIVE' | 'EXPIRED' | 'REVOKED';
  accessCount: number;
  recentAccesses: string[];
}
export interface PatientCareOverview {
  upcomingAppointments: UpcomingCareAppointment[];
  recentResults: RecentLabResult[];
  recentSummaries: RecentVisitSummary[];
  openTasks: FollowUpTask[];
  actionItems: CareAction[];
}
export interface DoctorFollowUpTask extends FollowUpTask {
  patientId: number;
  overdue: boolean;
}
export interface VisitSummary {
  appointmentId: number;
  summary: string;
  followUpInstructions: string;
  followUpDate: string | null;
  createdAt: string;
  updatedAt: string;
}
export interface PreVisitIntake {
  appointmentId: number;
  visitReason: string;
  recentUpdates: string | null;
  accessibilityNeeds: string | null;
  createdAt: string;
  updatedAt: string;
}
export interface Prescription { id: number; medication: string; dosage: string; instructions: string }
export type RefillRequestStatus = 'PENDING' | 'APPROVED' | 'DECLINED';
export interface RefillRequest {
  id: number;
  status: RefillRequestStatus;
  patientNote: string | null;
  doctorNote: string | null;
  requestedAt: string;
  reviewedAt: string | null;
}
export interface PatientPrescription {
  prescriptionId: number;
  appointmentId: number;
  doctorName: string;
  medication: string;
  dosage: string;
  instructions: string;
  canRequestRefill: boolean;
  refillRequests: RefillRequest[];
}
export interface MedicationDoseEvent {
  id: number;
  prescriptionId: number;
  appointmentId: number;
  patientId: number;
  medication: string;
  dosage: string;
  loggedAt: string;
  status: 'TAKEN' | 'MISSED';
  reviewedAt: string | null;
  reviewNote: string | null;
}
export type MedicationReconciliationPatientStatus = 'TAKING' | 'STOPPED' | 'UNSURE';
export type MedicationReconciliationDecision = 'CONFIRMED_CURRENT' | 'CONFIRMED_STOPPED' | 'FOLLOW_UP_REQUIRED';
export interface MedicationReconciliationEvent {
  id: number;
  prescriptionId: number;
  appointmentId: number;
  patientId: number;
  medication: string;
  dosage: string;
  patientStatus: MedicationReconciliationPatientStatus;
  patientNote: string | null;
  reportedAt: string;
  clinicianDecision: MedicationReconciliationDecision | null;
  clinicianNote: string | null;
  reviewedAt: string | null;
}
export interface DoctorRefillRequest {
  id: number;
  prescriptionId: number;
  appointmentId: number;
  patientId: number;
  medication: string;
  dosage: string;
  instructions: string;
  patientNote: string | null;
  requestedAt: string;
}
export interface Invoice {
  id: number;
  appointmentId: number;
  amount: number;
  currency: string;
  status: 'OPEN' | 'PAID';
  createdAt: string;
  paidAt: string | null;
}
export interface Notification {
  id: number;
  type: string;
  resourceId: number;
  createdAt: string;
  readAt: string | null;
}
export interface NotificationPreferences {
  inApp24Hours: boolean;
  email24Hours: boolean;
  inApp1Hour: boolean;
  email1Hour: boolean;
}
export interface AuditEvent {
  id: number;
  actorId: number;
  action: string;
  resourceType: string;
  resourceId: number;
  createdAt: string;
}
export interface AuditEventPage {
  content: AuditEvent[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
