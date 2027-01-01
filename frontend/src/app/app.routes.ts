import { Routes } from '@angular/router';
import { authGuard, roleGuard } from './core/auth.guard';
import { AuthPage } from './pages/auth.page';
import { OverviewPage } from './pages/overview.page';
import { DoctorsPage } from './pages/doctors.page';
import { AppointmentsPage } from './pages/appointments.page';
import { InvoicesPage } from './pages/invoices.page';
import { NotificationsPage } from './pages/notifications.page';
import { AuditPage } from './pages/audit.page';
import { AvailabilityPage } from './pages/availability.page';
import { NotificationPreferencesPage } from './pages/notification-preferences.page';
import { WaitlistPage } from './pages/waitlist.page';
import { ReviewModerationPage } from './pages/review-moderation.page';
import { DoctorReviewsPage } from './pages/doctor-reviews.page';
import { AccountSecurityPage } from './pages/account-security.page';

export const routes: Routes = [
  { path: 'login', component: AuthPage },
  { path: '', component: OverviewPage, canActivate: [authGuard] },
  { path: 'doctors', component: DoctorsPage, canActivate: [authGuard] },
  { path: 'appointments', component: AppointmentsPage, canActivate: [authGuard] },
  { path: 'availability', component: AvailabilityPage, canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'doctor/reviews', component: DoctorReviewsPage, canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'doctor/shared-medical-history', loadComponent: () => import('./pages/shared-medical-history.page').then(m => m.SharedMedicalHistoryPage), canActivate: [authGuard, roleGuard('DOCTOR')] },
  { path: 'profile', loadComponent: () => import('./pages/profile.page').then(m => m.ProfilePage), canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'invoices', component: InvoicesPage, canActivate: [authGuard, roleGuard('PATIENT', 'ADMIN')] },
  { path: 'notifications', component: NotificationsPage, canActivate: [authGuard] },
  { path: 'notification-preferences', component: NotificationPreferencesPage, canActivate: [authGuard] },
  { path: 'account-security', component: AccountSecurityPage, canActivate: [authGuard] },
  { path: 'waitlist', component: WaitlistPage, canActivate: [authGuard, roleGuard('PATIENT')] },
  { path: 'audit', component: AuditPage, canActivate: [authGuard, roleGuard('ADMIN')] },
  { path: 'admin/reviews', component: ReviewModerationPage, canActivate: [authGuard, roleGuard('ADMIN')] },
  { path: '**', redirectTo: '' },
];
