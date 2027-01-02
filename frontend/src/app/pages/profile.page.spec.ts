import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ProfilePage } from './profile.page';

describe('patient medical history', () => {
  const api = { get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn() };
  const grant = {
    id: 9, doctorId: 5, doctorName: 'Dr. Demo', grantedAt: '2027-01-01T10:00:00Z',
    expiresAt: '2027-01-31T10:00:00Z', revokedAt: null, status: 'ACTIVE',
  };
  const allergyReport = {
    id: 11, patientId: 1, doctorId: 5, doctorName: 'Dr. Demo', reportType: 'MISSING',
    allergen: 'Latex', patientDetails: 'Please review', allergiesAtReport: 'Penicillin',
    reportedAt: '2027-01-02T10:00:00Z', clinicianDecision: null, clinicianNote: null,
    clinicianConfirmedAllergies: null, reviewedAt: null,
  };
  const fhirShare = {
    id: 14, token: 'a'.repeat(43), categories: ['LAB_RESULT'], fromDate: null, throughDate: null,
    createdAt: '2027-01-02T10:00:00Z', expiresAt: '2027-01-09T10:00:00Z', revokedAt: null,
    status: 'ACTIVE', recipientEmail: 'clinician@example.com', accessCount: 0, recentAccesses: [],
  };
  let patientGrants: typeof grant[] = [];

  beforeEach(() => {
    patientGrants = [];
    api.get.mockReset().mockImplementation((path: string) => {
      if (path === '/patients/me') return of({ id: 1, name: 'Demo Patient', phone: null });
      if (path === '/patients/me/medical-history/access-grants') return of(patientGrants);
      if (path.startsWith('/patients/me/medical-history/access-activity?')) {
        return of({ content: [], page: 0, totalPages: 0, totalElements: 0 });
      }
      if (path === '/patients/me/fhir-shares') return of([]);
      if (path === '/doctors') return of([{ id: 5, name: 'Dr. Demo', specialization: 'General' }]);
      if (path === '/patients/me/medical-history/allergy-reconciliation') return of([]);
      return of({ allergies: 'Penicillin', conditions: 'Asthma' });
    });
    api.put.mockReset().mockReturnValue(of({ allergies: 'Penicillin', conditions: 'Asthma' }));
    api.post.mockReset().mockImplementation((path: string) => path.includes('allergy-reconciliation')
      ? of(allergyReport)
      : path === '/patients/me/fhir-shares' ? of(fhirShare) : of(grant));
    api.delete.mockReset().mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      imports: [ProfilePage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { account: signal({ id: 1, email: 'patient@example.com', role: 'PATIENT' }) } },
      ],
    });
  });

  it('loads the patient’s history and saves trimmed synthetic data', async () => {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(api.get).toHaveBeenCalledWith('/patients/me/medical-history');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')).not.toBeNull();
    });
    expect(root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')!.value).toBe('Penicillin');

    const allergies = root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')!;
    allergies.value = '  Latex  ';
    allergies.dispatchEvent(new Event('input'));
    const conditions = root.querySelector<HTMLTextAreaElement>('textarea[name="conditions"]')!;
    conditions.value = '  Asthma  ';
    conditions.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll<HTMLFormElement>('form'))[1].dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/patients/me/medical-history', {
      allergies: 'Latex', conditions: 'Asthma',
    });
    expect(root.textContent).toContain('Medical history saved.');
  });

  it('grants a selected doctor time-limited access and supports revocation', async () => {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector<HTMLSelectElement>('select[name="doctorId"]')).not.toBeNull();
    });
    const doctor = root.querySelector<HTMLSelectElement>('select[name="doctorId"]')!;
    doctor.selectedIndex = 1;
    doctor.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.access-grant-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patients/me/medical-history/access-grants', {
      doctorId: 5, durationDays: 30,
    });
    expect(root.textContent).toContain('Access granted to Dr. Demo.');

    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Revoke access')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/patients/me/medical-history/access-grants/9');
    expect(root.textContent).toContain('Access to Dr. Demo was revoked.');
  });

  it('creates a scoped expiring FHIR link and supports revocation', async () => {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    const recipientEmail = root.querySelector<HTMLInputElement>('input[name="fhirRecipientEmail"]')!;
    recipientEmail.value = 'clinician@example.com';
    recipientEmail.dispatchEvent(new Event('input', { bubbles: true }));
    const categories = root.querySelector<HTMLSelectElement>('select[name="fhirCategories"]')!;
    Array.from(categories.options).forEach(option => {
      option.selected = option.textContent?.trim() === 'Lab results';
    });
    categories.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.fhir-share-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patients/me/fhir-shares', {
      categories: ['LAB_RESULT'], fromDate: null, throughDate: null, durationDays: 7,
      recipientEmail: 'clinician@example.com',
    });
    const shareLink = root.querySelector<HTMLInputElement>('input[name="createdFhirShareUrl"]')!;
    expect(shareLink.value).toContain('/shared/fhir#token=');
    expect(shareLink.value).toContain('a'.repeat(43));

    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Revoke link')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/patients/me/fhir-shares/14');
    expect(root.textContent).toContain('The FHIR share link was revoked.');
    expect(root.querySelector('input[name="createdFhirShareUrl"]')).toBeNull();
  });

  it('shows successful external access timestamps for each share', async () => {
    api.get.mockImplementation((path: string) => {
      if (path === '/patients/me/fhir-shares') {
        return of([{
          ...fhirShare,
          token: null,
          accessCount: 2,
          recentAccesses: ['2027-01-02T10:00:00Z', '2027-01-02T09:00:00Z'],
        }]);
      }
      if (path === '/patients/me') return of({ id: 1, name: 'Demo Patient', phone: null });
      if (path === '/patients/me/medical-history/access-grants') return of([]);
      if (path.startsWith('/patients/me/medical-history/access-activity?')) {
        return of({ content: [], page: 0, totalPages: 0, totalElements: 0 });
      }
      if (path === '/doctors') return of([]);
      if (path === '/patients/me/medical-history/allergy-reconciliation') return of([]);
      return of({ allergies: 'Penicillin', conditions: 'Asthma' });
    });

    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('2 successful accesses');
    expect(root.textContent).toContain('Opened');
  });

  it('filters clinician access activity and revokes an active grant', async () => {
    patientGrants = [grant];
    const originalGet = api.get.getMockImplementation()!;
    api.get.mockImplementation((path: string) => {
      if (path.startsWith('/patients/me/medical-history/access-activity?')) {
        return of({
          content: [{ id: 1, doctorId: 5, doctorName: 'Dr. Demo',
            type: 'TIMELINE', accessedAt: '2027-01-02T10:00:00Z' }],
          page: 0, totalPages: 1, totalElements: 1,
        });
      }
      return originalGet(path);
    });
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Shared timeline');
    expect(root.textContent).toContain('Dr. Demo');

    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(Array.from(root.querySelectorAll('select[name="activityDoctor"] option'))
        .some(option => option.textContent?.trim() === 'Dr. Demo')).toBe(true);
    });
    const doctor = root.querySelector<HTMLSelectElement>('select[name="activityDoctor"]')!;
    doctor.value = Array.from(doctor.options).find(option => option.textContent?.trim() === 'Dr. Demo')!.value;
    doctor.dispatchEvent(new Event('change'));
    const type = root.querySelector<HTMLSelectElement>('select[name="activityType"]')!;
    type.value = 'TIMELINE';
    type.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.activity-filter-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.get).toHaveBeenCalledWith(
      '/patients/me/medical-history/access-activity?page=0&doctorId=5&type=TIMELINE',
    );

    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Revoke access for Dr. Demo')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/patients/me/medical-history/access-grants/9');
    expect(root.textContent).toContain('Access to Dr. Demo was revoked.');
    expect(root.textContent).not.toContain('Revoke access for Dr. Demo');
  });

  it('shows an error when access activity cannot be loaded', async () => {
    const originalGet = api.get.getMockImplementation()!;
    api.get.mockImplementation((path: string) => path.startsWith('/patients/me/medical-history/access-activity?')
      ? throwError(() => new Error('unavailable')) : originalGet(path));
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Something went wrong.');
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('No matching activity');
  });

  it('keeps the applied activity filters while paging', async () => {
    const originalGet = api.get.getMockImplementation()!;
    api.get.mockImplementation((path: string) => {
      if (path.startsWith('/patients/me/medical-history/access-activity?')) {
        return of({ content: [], page: path.includes('page=1') ? 1 : 0, totalPages: 2, totalElements: 21 });
      }
      return originalGet(path);
    });
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const type = root.querySelector<HTMLSelectElement>('select[name="activityType"]')!;
    type.value = 'TIMELINE';
    type.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.activity-filter-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    type.value = 'MEDICAL_HISTORY';
    type.dispatchEvent(new Event('change'));
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Next')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.get).toHaveBeenLastCalledWith('/patients/me/medical-history/access-activity?page=1&type=TIMELINE');
    expect(root.textContent).toContain('Page 2 of 2');
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Previous')!.click();
    await fixture.whenStable();
    expect(api.get).toHaveBeenLastCalledWith('/patients/me/medical-history/access-activity?page=0&type=TIMELINE');
  });

  it('sends allergy reports only to a doctor with active access without changing the existing list', async () => {
    patientGrants = [grant];
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector<HTMLSelectElement>('select[name="allergyDoctorId"]')).not.toBeNull();
    });
    const doctor = root.querySelector<HTMLSelectElement>('select[name="allergyDoctorId"]')!;
    doctor.selectedIndex = 1;
    doctor.dispatchEvent(new Event('change'));
    const allergen = root.querySelector<HTMLInputElement>('input[name="allergen"]')!;
    allergen.value = 'Latex';
    allergen.dispatchEvent(new Event('input'));
    const details = root.querySelector<HTMLTextAreaElement>('textarea[name="allergyReportDetails"]')!;
    details.value = 'Please review';
    details.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.allergy-report-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patients/me/medical-history/allergy-reconciliation', {
      doctorId: 5, reportType: 'MISSING', allergen: 'Latex', details: 'Please review',
    });
    expect(root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')!.value).toBe('Penicillin');
    expect(root.textContent).toContain('Your allergy report was sent to the selected doctor.');
    expect(root.textContent).toContain('Awaiting clinician review');
  });
});
