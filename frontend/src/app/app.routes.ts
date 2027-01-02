import { Routes } from '@angular/router';
import { authGuard, fhirShareAuthGuard, roleGuard } from './core/auth.guard';
import { AuthPage } from './pages/auth.page';
import { OverviewPage } from './pages/overview.page';
import { DoctorsPage } from './pages/doctors.page';
import { InvoicesPage } from './pages/invoices.page';
import { NotificationsPage } from './pages/notifications.page';
import { AuditPage } from './pages/audit.page';
import { AvailabilityPage } from './pages/availability.page';
import { NotificationPreferencesPage } from './pages/notification-preferences.page';
import { WaitlistPage } from './pages/waitlist.page';
import { ReviewModerationPage } from './pages/review-moderation.page';
import { DoctorReviewsPage } from './pages/doctor-reviews.page';
import { ReferralsPage } from './pages/referrals.page';
import { PreventiveCarePage } from './pages/preventive-care.page';

export const routes: Routes = [
  { path: 'login', component: AuthPage },
  { path: 'doctor-invitation', loadComponent: () => import('./pages/doctor-invitation.page').then(m => m.DoctorInvitationPage) },
  { path: '', component: OverviewPage, canActivate: [authGuard] },
  { path: 'doctors', component: DoctorsPage, canActivate: [authGuard] },
  { path: 'appointments', loadComponent: () => import('./pages/appointments.page').then(m => m.AppointmentsPage), canActivate: [authGuard] },
  { path: 'medications', loadComponent: () => import('./pages/medications.page').then(m => m.MedicationsPage), canActivate: [authGuard, roleGuard('PATIENT', 'DOCTOR')] },
  { path: 'referrals', component: ReferralsPage, canActivate: [authGuard, roleGuard('PATIENT', 'DOCTOR')] },
  { path: 'preventive-care', component: PreventiveCarePage, canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'timeline', loadComponent: () => import('./pages/patient-timeline.page').then(m => m.PatientTimelinePage), canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'shared/fhir', loadComponent: () => import('./pages/external-fhir-share.page').then(m => m.ExternalFhirSharePage), canActivate: [fhirShareAuthGuard] },
  { path: 'doctor/patient-timeline/:patientId', loadComponent: () => import('./pages/patient-timeline.page').then(m => m.PatientTimelinePage), canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'availability', component: AvailabilityPage, canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'doctor/reviews', component: DoctorReviewsPage, canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'doctor/lab-result-follow-ups', loadComponent: () => import('./pages/doctor-lab-result-follow-ups.page').then(m => m.DoctorLabResultFollowUpsPage), canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'doctor/shared-medical-history', loadComponent: () => import('./pages/shared-medical-history.page').then(m => m.SharedMedicalHistoryPage), canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'profile', loadComponent: () => import('./pages/profile.page').then(m => m.ProfilePage), canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'invoices', component: InvoicesPage, canActivate: [authGuard, roleGuard('PATIENT', 'ADMIN')] },
  { path: 'notifications', component: NotificationsPage, canActivate: [authGuard] },
  { path: 'notification-preferences', component: NotificationPreferencesPage, canActivate: [authGuard] },
  { path: 'account-security', loadComponent: () => import('./pages/account-security.page').then(m => m.AccountSecurityPage), canActivate: [authGuard] },
  { path: 'waitlist', component: WaitlistPage, canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'audit', component: AuditPage, canActivate: [authGuard, roleGuard('ADMIN')] },
  { path: 'admin/reviews', component: ReviewModerationPage, canActivate: [authGuard, roleGuard('ADMIN')] },
  { path: '**', redirectTo: '' },
];
