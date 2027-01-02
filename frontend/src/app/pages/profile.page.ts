import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import {
  AllergyReconciliationReport, Doctor, PatientAccessActivityPage, PatientFhirShare, PatientMedicalHistory,
  PatientMedicalHistoryAccessGrant, PatientProfile, TimelineCategory,
} from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR DETAILS</div><h1>My profile</h1><p>Manage your personal details and synthetic medical history for this demo workspace.</p></div></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card narrow-card"><div class="profile-heading"><div class="profile-avatar">{{ (auth.account()?.email || 'P').charAt(0).toUpperCase() }}</div><div><h2>Personal details</h2><p class="muted">{{ auth.account()?.email }}</p></div></div>
      @if (loading()) { <div class="loading">Loading profile…</div> } @else {
        <form #profileForm="ngForm" (ngSubmit)="save()" class="form-stack">
          <label>Full name<input name="name" required maxlength="120" [(ngModel)]="name" placeholder="Demo Patient"></label>
          <label>Phone number <span class="optional">Optional</span><input name="phone" type="tel" maxlength="30" [(ngModel)]="phone" placeholder="555-0101"></label>
          <button class="button primary" type="submit" [disabled]="profileForm.invalid || busy()">{{ busy() ? 'Saving…' : 'Save changes' }}</button>
        </form>
      }
    </section>
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">HEALTH HISTORY</div><h2>Allergies and ongoing conditions</h2>
      <p class="notice warning">Use synthetic demo information only. Doctors need your active permission to read it, including before appointments.</p>
      @if (historyError()) { <div class="notice error" role="alert">{{ historyError() }}</div> }
      @if (historySuccess()) { <div class="notice success" role="status">{{ historySuccess() }}</div> }
      @if (loading()) { <div class="loading">Loading medical history…</div> } @else {
        <form #historyForm="ngForm" (ngSubmit)="saveMedicalHistory()" class="form-stack">
          <label>Allergies<textarea name="allergies" maxlength="2000" rows="3" [(ngModel)]="allergies" placeholder="List known allergies, or leave blank"></textarea></label>
          <label>Ongoing conditions<textarea name="conditions" maxlength="2000" rows="3" [(ngModel)]="conditions" placeholder="List ongoing conditions, or leave blank"></textarea></label>
          <small class="form-help">Each field is limited to 2000 characters. Leave a field blank to clear it.</small>
          <button class="button primary" type="submit" [disabled]="historyBusy()">{{ historyBusy() ? 'Saving…' : 'Save medical history' }}</button>
        </form>
      }
    </section>
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">PATIENT-REPORTED</div><h2>Allergy reconciliation</h2>
      <p class="muted">Send a missing, incorrect, or uncertain allergy report to a doctor with active access. Reports do not change your allergy list; only a doctor’s explicit confirmation can save an updated list.</p>
      @if (allergyReportError()) { <div class="notice error" role="alert">{{ allergyReportError() }}</div> }
      @if (allergyReportSuccess()) { <div class="notice success" role="status">{{ allergyReportSuccess() }}</div> }
      @if (activeGrants().length === 0) {
        <div class="empty"><strong>No doctor has active access</strong><p>Grant a doctor access before sending an allergy report.</p></div>
      } @else {
        <form #allergyReportForm="ngForm" class="form-stack allergy-report-form" (ngSubmit)="reportAllergy()">
          <label>Doctor with active access
            <select name="allergyDoctorId" required [(ngModel)]="selectedAllergyDoctorId">
              <option [ngValue]="null" disabled>Select a doctor</option>
              @for (grant of activeGrants(); track grant.id) {
                <option [ngValue]="grant.doctorId">{{ grant.doctorName }}</option>
              }
            </select>
          </label>
          <label>Report type
            <select name="allergyReportType" required [(ngModel)]="allergyReportType">
              <option value="MISSING">Missing allergy</option>
              <option value="CORRECTION">Incorrect allergy information</option>
              <option value="UNSURE">Unsure about an allergy</option>
            </select>
          </label>
          <label>Allergen<input name="allergen" required maxlength="200" [(ngModel)]="allergen"
                               placeholder="Enter the allergy you want reviewed"></label>
          <label>Details <span class="optional">Optional</span>
            <textarea name="allergyReportDetails" maxlength="500" rows="3" [(ngModel)]="allergyReportDetails"
                      placeholder="Add context for your doctor"></textarea>
          </label>
          <button class="button primary" type="submit"
                  [disabled]="allergyReportForm.invalid || allergyReportBusy()">
            {{ allergyReportBusy() ? 'Sending…' : 'Send allergy report' }}
          </button>
        </form>
      }
      @if (allergyReportsLoading()) { <div class="loading">Loading allergy reports…</div> }
      @else if (allergyReports().length === 0) {
        <div class="empty"><strong>No allergy reports</strong><p>Reports and clinician decisions will appear here.</p></div>
      }
      @for (report of allergyReports(); track report.id) {
        <div class="detail-section">
          <strong>{{ report.allergen }} · {{ report.reportType.toLowerCase() }}</strong>
          <small>Sent to {{ report.doctorName }} · {{ report.reportedAt | date:'medium' }}</small>
          @if (report.patientDetails) { <p class="preserve-lines">{{ report.patientDetails }}</p> }
          <p>{{ report.clinicianDecision ? decisionLabel(report.clinicianDecision) : 'Awaiting clinician review' }}</p>
          @if (report.clinicianNote) { <p class="preserve-lines"><strong>Clinician note:</strong> {{ report.clinicianNote }}</p> }
          @if (report.clinicianDecision === 'CONFIRMED') {
            <p>Clinician-confirmed allergy list: {{ report.clinicianConfirmedAllergies || 'None recorded' }}</p>
          }
        </div>
      }
    </section>
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">PATIENT-CONTROLLED SHARING</div><h2>Doctors with access</h2>
      <p class="muted">Choose a doctor and access duration. You can revoke permission at any time; access expires within 90 days.</p>
      @if (sharingError()) { <div class="notice error" role="alert">{{ sharingError() }}</div> }
      @if (sharingSuccess()) { <div class="notice success" role="status">{{ sharingSuccess() }}</div> }
      @if (sharingLoading()) { <div class="loading">Loading access permissions…</div> } @else {
        <form #shareForm="ngForm" class="form-stack access-grant-form" (ngSubmit)="grantAccess()">
          <label>Doctor
            <select name="doctorId" required [(ngModel)]="selectedDoctorId">
              <option [ngValue]="null" disabled>Select a doctor</option>
              @for (doctor of doctors(); track doctor.id) {
                <option [ngValue]="doctor.id">{{ doctor.name }} · {{ doctor.specialization }}</option>
              }
            </select>
          </label>
          <label>Access duration
            <select name="durationDays" required [(ngModel)]="durationDays">
              <option [ngValue]="7">7 days</option>
              <option [ngValue]="30">30 days</option>
              <option [ngValue]="90">90 days</option>
            </select>
          </label>
          <button class="button primary" type="submit"
                  [disabled]="shareForm.invalid || selectedDoctorId === null || sharingBusy()">
            {{ sharingBusy() ? 'Granting…' : 'Grant access' }}
          </button>
        </form>
        @if (grants().length === 0) {
          <div class="empty"><strong>No doctors have access</strong><p>Grant access only when you want a doctor to read your history.</p></div>
        }
        @for (grant of grants(); track grant.id) {
          <div class="list-row">
            <div class="list-avatar">◉</div>
            <div class="row-main">
              <strong>{{ grant.doctorName }}</strong>
              <small>{{ grant.status.toLowerCase() }} · Expires {{ grant.expiresAt | date:'medium' }}</small>
            </div>
            @if (grant.status === 'ACTIVE') {
              <button class="button subtle" type="button" (click)="revokeAccess(grant)"
                      [disabled]="sharingBusy()">Revoke access</button>
            }
          </div>
        }
      }
    </section>
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">YOUR PRIVACY</div><h2>Clinician access activity</h2>
      <p class="muted">Successful doctor reads of your medical history and shared timeline appear here.
        FHIR share openings are listed separately below. Other record access is not included.</p>
      <form class="form-stack activity-filter-form" (ngSubmit)="applyActivityFilters()">
        <label>Doctor
          <select name="activityDoctor" [(ngModel)]="activityDoctorId">
            <option [ngValue]="null">All doctors</option>
            @for (doctor of doctors(); track doctor.id) {
              <option [ngValue]="doctor.id">{{ doctor.name }}</option>
            }
          </select>
        </label>
        <label>Record
          <select name="activityType" [(ngModel)]="activityType">
            <option value="">All records</option>
            <option value="MEDICAL_HISTORY">Medical history</option>
            <option value="TIMELINE">Shared timeline</option>
          </select>
        </label>
        <button class="button subtle" type="submit" [disabled]="activityLoading()">Apply filters</button>
      </form>
      @if (activityError()) { <div class="notice error" role="alert">{{ activityError() }}</div> }
      @if (sharingError()) { <p class="notice error" role="alert">{{ sharingError() }}</p> }
      @if (sharingSuccess()) { <p class="notice success" role="status">{{ sharingSuccess() }}</p> }
      @if (activityLoading()) { <div class="loading">Loading access activity…</div> }
      @else if (activityPage(); as activity) {
        @if (activity.content.length === 0) {
          <div class="empty"><strong>No matching activity</strong></div>
        }
        @for (entry of activity.content; track entry.id) {
          <div class="detail-section">
            <strong>{{ entry.doctorName }}</strong>
            <small>{{ entry.type === 'MEDICAL_HISTORY' ? 'Medical history' : 'Shared timeline' }} · {{ entry.accessedAt | date:'medium' }}</small>
            @if (activeGrantFor(entry.doctorId); as grant) {
              <button class="button subtle" type="button" (click)="revokeAccess(grant)"
                      [disabled]="sharingBusy()">Revoke access for {{ entry.doctorName }}</button>
            }
          </div>
        }
        @if (activity.totalPages > 1) {
          <div>
            <button class="button subtle" type="button" (click)="loadAccessActivity(activity.page - 1)"
                    [disabled]="activity.page === 0">Previous</button>
            <span> Page {{ activity.page + 1 }} of {{ activity.totalPages }} </span>
            <button class="button subtle" type="button" (click)="loadAccessActivity(activity.page + 1)"
                    [disabled]="activity.page + 1 >= activity.totalPages">Next</button>
          </div>
        }
      }
    </section>
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">FHIR R4 SHARING</div><h2>Share selected timeline records</h2>
      <p class="notice warning">The recipient must sign in to an active doctor account with a verified email matching the address you enter.
        This account check does not verify professional licensure. Revocation cannot retract data already downloaded.
        Do not use real patient data.</p>
      @if (fhirShareError()) { <div class="notice error" role="alert">{{ fhirShareError() }}</div> }
      @if (fhirShareSuccess()) { <div class="notice success" role="status">{{ fhirShareSuccess() }}</div> }
      @if (createdShareUrl()) {
        <div class="detail-section">
          <strong>Copy this link now</strong>
          <p>Send it only to {{ createdShareRecipientEmail() }}. The secret is shown only once and is not stored in your account.</p>
          <label>Time-limited share link
            <input name="createdFhirShareUrl" readonly [value]="createdShareUrl()">
          </label>
          <button class="button subtle" type="button" (click)="dismissCreatedShareLink()">Hide link</button>
        </div>
      }
      <form #fhirShareForm="ngForm" class="form-stack fhir-share-form" (ngSubmit)="createFhirShare()">
        <label>Record categories
          <select name="fhirCategories" multiple size="7" required [(ngModel)]="selectedFhirCategories">
            @for (category of fhirShareCategories; track category.value) {
              <option [ngValue]="category.value">{{ category.label }}</option>
            }
          </select>
        </label>
        <label>Recipient email address
          <input name="fhirRecipientEmail" type="email" required maxlength="254"
                 [(ngModel)]="fhirRecipientEmail" placeholder="clinician@example.com">
        </label>
        <small class="form-help">The address must match an email-verified doctor account in this demo.</small>
        <small class="form-help">Select only the categories you intend to share. Hold Ctrl (Windows/Linux) or Command (Mac) to choose more than one.</small>
        <label>From date <span class="optional">Optional</span>
          <input name="fhirFromDate" type="date" [(ngModel)]="fhirFromDate">
        </label>
        <label>Through date <span class="optional">Optional</span>
          <input name="fhirThroughDate" type="date" [(ngModel)]="fhirThroughDate">
        </label>
        @if (invalidFhirShareDateRange()) {
          <p class="notice error" role="alert">The start date must be on or before the end date.</p>
        }
        <label>Link expires after
          <select name="fhirDurationDays" required [(ngModel)]="fhirDurationDays">
            <option [ngValue]="1">1 day</option>
            <option [ngValue]="7">7 days</option>
            <option [ngValue]="30">30 days</option>
          </select>
        </label>
        <button class="button primary" type="submit"
                [disabled]="fhirShareForm.invalid || selectedFhirCategories.length === 0 || invalidFhirShareDateRange() || fhirShareBusy()">
          {{ fhirShareBusy() ? 'Creating…' : 'Create secure FHIR link' }}
        </button>
      </form>
      @if (fhirSharesLoading()) { <div class="loading">Loading FHIR share history…</div> }
      @else if (fhirShares().length === 0) {
        <div class="empty"><strong>No FHIR shares created</strong><p>Created shares and access timestamps will appear here.</p></div>
      }
      @for (share of fhirShares(); track share.id) {
        <div class="detail-section">
          <strong>FHIR R4 share · {{ share.status.toLowerCase() }}</strong>
          <small>Recipient email: {{ share.recipientEmail }}</small>
          <small>Created {{ share.createdAt | date:'medium' }} · Expires {{ share.expiresAt | date:'medium' }}</small>
          <small>Categories: {{ formatCategories(share.categories) }}</small>
          <small>Date range: {{ share.fromDate || 'Any date' }} – {{ share.throughDate || 'Any date' }}</small>
          <small>{{ share.accessCount }} successful access{{ share.accessCount === 1 ? '' : 'es' }}</small>
          @for (accessedAt of share.recentAccesses; track $index) {
            <small>Opened {{ accessedAt | date:'medium' }}</small>
          }
          @if (share.status === 'ACTIVE') {
            <button class="button subtle" type="button" (click)="revokeFhirShare(share)"
                    [disabled]="fhirShareBusy()">Revoke link</button>
          }
        </div>
      }
    </section>
  `,
})
export class ProfilePage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly historyBusy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly historyError = signal('');
  protected readonly historySuccess = signal('');
  protected readonly sharingLoading = signal(true);
  protected readonly sharingBusy = signal(false);
  protected readonly sharingError = signal('');
  protected readonly sharingSuccess = signal('');
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly grants = signal<PatientMedicalHistoryAccessGrant[]>([]);
  protected readonly activityPage = signal<PatientAccessActivityPage | null>(null);
  protected readonly activityLoading = signal(true);
  protected readonly activityError = signal('');
  protected readonly allergyReports = signal<AllergyReconciliationReport[]>([]);
  protected readonly allergyReportsLoading = signal(true);
  protected readonly allergyReportBusy = signal(false);
  protected readonly allergyReportError = signal('');
  protected readonly allergyReportSuccess = signal('');
  protected readonly fhirSharesLoading = signal(true);
  protected readonly fhirShareBusy = signal(false);
  protected readonly fhirShareError = signal('');
  protected readonly fhirShareSuccess = signal('');
  protected readonly fhirShares = signal<PatientFhirShare[]>([]);
  protected readonly createdShareUrl = signal('');
  protected readonly createdShareRecipientEmail = signal('');
  private readonly createdShareId = signal<number | null>(null);
  protected readonly fhirShareCategories: Array<{ value: TimelineCategory; label: string }> = [
    { value: 'APPOINTMENT', label: 'Appointments' },
    { value: 'VISIT_SUMMARY', label: 'Visit summaries' },
    { value: 'LAB_RESULT', label: 'Lab results' },
    { value: 'MEDICATION_RECONCILIATION', label: 'Medication reports' },
    { value: 'REFERRAL', label: 'Referrals' },
    { value: 'PREVENTIVE_CARE', label: 'Preventive care' },
    { value: 'FOLLOW_UP_TASK', label: 'Follow-up tasks' },
  ];
  protected name = '';
  protected phone = '';
  protected allergies = '';
  protected conditions = '';
  protected selectedDoctorId: number | null = null;
  protected durationDays = 30;
  protected activityDoctorId: number | null = null;
  protected activityType: '' | 'MEDICAL_HISTORY' | 'TIMELINE' = '';
  private appliedActivityDoctorId: number | null = null;
  private appliedActivityType: '' | 'MEDICAL_HISTORY' | 'TIMELINE' = '';
  protected selectedAllergyDoctorId: number | null = null;
  protected allergyReportType: AllergyReconciliationReport['reportType'] = 'MISSING';
  protected allergen = '';
  protected allergyReportDetails = '';
  protected selectedFhirCategories: TimelineCategory[] = [];
  protected fhirFromDate = '';
  protected fhirThroughDate = '';
  protected fhirDurationDays = 7;
  protected fhirRecipientEmail = '';

  async ngOnInit(): Promise<void> {
    await Promise.all([
      this.loadProfile(), this.loadMedicalHistory(), this.loadSharing(), this.loadAllergyReports(),
      this.loadFhirShares(), this.loadAccessActivity(0),
    ]);
    this.loading.set(false);
  }
  protected activeGrants(): PatientMedicalHistoryAccessGrant[] {
    return this.grants().filter(grant => grant.status === 'ACTIVE');
  }
  protected activeGrantFor(doctorId: number): PatientMedicalHistoryAccessGrant | undefined {
    return this.activeGrants().find(grant => grant.doctorId === doctorId);
  }
  protected applyActivityFilters(): void {
    this.appliedActivityDoctorId = this.activityDoctorId;
    this.appliedActivityType = this.activityType;
    void this.loadAccessActivity(0);
  }
  protected async loadAccessActivity(page: number): Promise<void> {
    this.activityLoading.set(true);
    this.activityError.set('');
    const params = new URLSearchParams({ page: String(page) });
    if (this.appliedActivityDoctorId !== null) params.set('doctorId', String(this.appliedActivityDoctorId));
    if (this.appliedActivityType) params.set('type', this.appliedActivityType);
    try {
      this.activityPage.set(await firstValueFrom(
        this.api.get<PatientAccessActivityPage>(`/patients/me/medical-history/access-activity?${params}`),
      ));
    } catch (error: unknown) {
      this.activityPage.set(null);
      this.activityError.set(errorMessage(error));
    } finally {
      this.activityLoading.set(false);
    }
  }
  protected categoryLabel(category: TimelineCategory): string {
    return this.fhirShareCategories.find(item => item.value === category)?.label ?? category;
  }
  protected formatCategories(categories: TimelineCategory[]): string {
    return categories.map(category => this.categoryLabel(category)).join(', ');
  }
  protected invalidFhirShareDateRange(): boolean {
    return Boolean(this.fhirFromDate && this.fhirThroughDate && this.fhirFromDate > this.fhirThroughDate);
  }
  private async loadAllergyReports(): Promise<void> {
    this.allergyReportsLoading.set(true);
    this.allergyReportError.set('');
    try {
      this.allergyReports.set(await firstValueFrom(
        this.api.get<AllergyReconciliationReport[]>('/patients/me/medical-history/allergy-reconciliation'),
      ));
    } catch (error: unknown) {
      this.allergyReportError.set(errorMessage(error));
    } finally {
      this.allergyReportsLoading.set(false);
    }
  }
  protected async reportAllergy(): Promise<void> {
    if (this.selectedAllergyDoctorId === null || !this.allergen.trim()) return;
    this.allergyReportBusy.set(true);
    this.allergyReportError.set('');
    this.allergyReportSuccess.set('');
    try {
      const report = await firstValueFrom(this.api.post<AllergyReconciliationReport>(
        '/patients/me/medical-history/allergy-reconciliation',
        {
          doctorId: this.selectedAllergyDoctorId,
          reportType: this.allergyReportType,
          allergen: this.allergen.trim(),
          details: this.allergyReportDetails.trim() || null,
        },
      ));
      this.allergyReports.update(reports => [report, ...reports]);
      this.allergyReportSuccess.set('Your allergy report was sent to the selected doctor.');
      this.allergen = '';
      this.allergyReportDetails = '';
    } catch (error: unknown) {
      this.allergyReportError.set(errorMessage(error));
    } finally {
      this.allergyReportBusy.set(false);
    }
  }
  protected decisionLabel(decision: NonNullable<AllergyReconciliationReport['clinicianDecision']>): string {
    return decision === 'CONFIRMED' ? 'Confirmed' :
      decision === 'NOT_CONFIRMED' ? 'Not confirmed' : 'Follow-up required';
  }
  private async loadProfile(): Promise<void> {
    try {
      const profile = await firstValueFrom(this.api.get<PatientProfile>('/patients/me'));
      this.name = profile.name;
      this.phone = profile.phone ?? '';
    } catch (error: unknown) {
      if (!(error instanceof HttpErrorResponse && error.status === 404)) this.error.set(errorMessage(error));
    }
  }
  private async loadMedicalHistory(): Promise<void> {
    try {
      const history = await firstValueFrom(this.api.get<PatientMedicalHistory>('/patients/me/medical-history'));
      this.allergies = history.allergies ?? '';
      this.conditions = history.conditions ?? '';
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    }
  }
  private async loadSharing(): Promise<void> {
    this.sharingLoading.set(true);
    this.sharingError.set('');
    try {
      const [doctors, grants] = await Promise.all([
        firstValueFrom(this.api.get<Doctor[]>('/doctors')),
        firstValueFrom(this.api.get<PatientMedicalHistoryAccessGrant[]>('/patients/me/medical-history/access-grants')),
      ]);
      this.doctors.set(doctors);
      this.grants.set(grants);
    } catch (error: unknown) {
      this.sharingError.set(errorMessage(error));
    } finally {
      this.sharingLoading.set(false);
    }
  }
  private async loadFhirShares(): Promise<void> {
    this.fhirSharesLoading.set(true);
    this.fhirShareError.set('');
    try {
      this.fhirShares.set(await firstValueFrom(
        this.api.get<PatientFhirShare[]>('/patients/me/fhir-shares'),
      ));
    } catch (error: unknown) {
      this.fhirShareError.set(errorMessage(error));
    } finally {
      this.fhirSharesLoading.set(false);
    }
  }
  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.put<PatientProfile>('/patients/me', { name: this.name.trim(), phone: this.phone || null }));
      this.success.set('Profile saved.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async saveMedicalHistory(): Promise<void> {
    this.historyBusy.set(true);
    this.historyError.set('');
    this.historySuccess.set('');
    try {
      const history = await firstValueFrom(this.api.put<PatientMedicalHistory>('/patients/me/medical-history', {
        allergies: this.allergies.trim() || null,
        conditions: this.conditions.trim() || null,
      }));
      this.allergies = history.allergies ?? '';
      this.conditions = history.conditions ?? '';
      this.historySuccess.set('Medical history saved.');
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    } finally {
      this.historyBusy.set(false);
    }
  }
  protected async grantAccess(): Promise<void> {
    if (this.selectedDoctorId === null) return;
    this.sharingBusy.set(true);
    this.sharingError.set('');
    this.sharingSuccess.set('');
    try {
      const grant = await firstValueFrom(this.api.post<PatientMedicalHistoryAccessGrant>(
        '/patients/me/medical-history/access-grants',
        { doctorId: this.selectedDoctorId, durationDays: this.durationDays },
      ));
      this.grants.update(items => [grant, ...items]);
      this.sharingSuccess.set(`Access granted to ${grant.doctorName}.`);
      this.selectedDoctorId = null;
    } catch (error: unknown) {
      this.sharingError.set(errorMessage(error));
    } finally {
      this.sharingBusy.set(false);
    }
  }
  protected async revokeAccess(grant: PatientMedicalHistoryAccessGrant): Promise<void> {
    this.sharingBusy.set(true);
    this.sharingError.set('');
    this.sharingSuccess.set('');
    try {
      await firstValueFrom(this.api.delete<void>(`/patients/me/medical-history/access-grants/${grant.id}`));
      this.grants.update(items => items.map(item => item.id === grant.id
        ? { ...item, status: 'REVOKED', revokedAt: new Date().toISOString() }
        : item));
      this.sharingSuccess.set(`Access to ${grant.doctorName} was revoked.`);
    } catch (error: unknown) {
      this.sharingError.set(errorMessage(error));
    } finally {
      this.sharingBusy.set(false);
    }
  }
  protected async createFhirShare(): Promise<void> {
    if (this.selectedFhirCategories.length === 0 || this.invalidFhirShareDateRange()) return;
    this.fhirShareBusy.set(true);
    this.fhirShareError.set('');
    this.fhirShareSuccess.set('');
    this.dismissCreatedShareLink();
    try {
      const share = await firstValueFrom(this.api.post<PatientFhirShare>('/patients/me/fhir-shares', {
        categories: this.selectedFhirCategories,
        fromDate: this.fhirFromDate || null,
        throughDate: this.fhirThroughDate || null,
        durationDays: this.fhirDurationDays,
        recipientEmail: this.fhirRecipientEmail.trim(),
      }));
      if (!share.token) throw new Error('The secure share token was not returned.');
      const { token, ...summary } = share;
      this.fhirShares.update(items => [{ ...summary, token: null }, ...items]);
      this.createdShareId.set(share.id);
      this.createdShareRecipientEmail.set(share.recipientEmail);
      this.createdShareUrl.set(`${window.location.origin}/shared/fhir#token=${encodeURIComponent(token)}`);
      this.fhirShareSuccess.set('Share created. Copy the link and send it to the selected recipient.');
    } catch (error: unknown) {
      this.fhirShareError.set(errorMessage(error));
    } finally {
      this.fhirShareBusy.set(false);
    }
  }
  protected dismissCreatedShareLink(): void {
    this.createdShareUrl.set('');
    this.createdShareRecipientEmail.set('');
    this.createdShareId.set(null);
  }
  protected async revokeFhirShare(share: PatientFhirShare): Promise<void> {
    this.fhirShareBusy.set(true);
    this.fhirShareError.set('');
    this.fhirShareSuccess.set('');
    try {
      await firstValueFrom(this.api.delete<void>(`/patients/me/fhir-shares/${share.id}`));
      this.fhirShares.update(items => items.map(item => item.id === share.id
        ? { ...item, status: 'REVOKED', revokedAt: new Date().toISOString() }
        : item));
      if (this.createdShareId() === share.id) this.dismissCreatedShareLink();
      this.fhirShareSuccess.set('The FHIR share link was revoked.');
    } catch (error: unknown) {
      this.fhirShareError.set(errorMessage(error));
    } finally {
      this.fhirShareBusy.set(false);
    }
  }
}
