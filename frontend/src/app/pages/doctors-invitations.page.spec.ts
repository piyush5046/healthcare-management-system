import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { DoctorsPage } from './doctors.page';

describe('doctor invitations', () => {
  const invitation = {
    doctorId: 7, name: 'Demo Doctor', email: 'doctor@example.com',
    sentAt: '2090-01-01T10:00:00Z', expiresAt: '2090-01-02T10:00:00Z',
    status: 'PENDING', deliveryStatus: 'FAILED', deliveryAttempts: 5, lastAttemptAt: '2090-01-02T08:00:00Z',
    nextAttemptAt: null, deliveryError: 'SMTP_ERROR',
  };
  const api = { get: vi.fn(), post: vi.fn(), delete: vi.fn() };

  beforeEach(() => {
    api.get.mockReset().mockImplementation((path: string) =>
      of(path === '/doctors/invitations' ? [invitation] : []));
    api.post.mockReset().mockImplementation((path: string) =>
      of(path.endsWith('/resend') ? invitation : { id: 7 }));
    api.delete.mockReset().mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      imports: [DoctorsPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { account: signal({ role: 'ADMIN' }) } },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => null } } } },
      ],
    });
  });

  it('creates invitations without an administrator-selected password', async () => {
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    for (const [name, value] of Object.entries({
      name: 'Demo Doctor', specialization: 'General', email: 'doctor@example.com',
    })) {
      const input = root.querySelector<HTMLInputElement>(`input[name="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/doctors', {
      name: 'Demo Doctor', specialization: 'General', email: 'doctor@example.com',
    });
    expect(root.textContent).toContain('Doctor invitation created');
  });

  it('resends and revokes an invitation and reports failures', async () => {
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const button = (label: string) => Array.from(root.querySelectorAll('button'))
      .find(item => item.textContent?.trim() === label)!;
    button('Resend').click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/doctors/invitations/7/resend', {});
    expect(root.textContent).toContain('Previous links no longer work');
    api.delete.mockReturnValueOnce(throwError(() => new Error('Revoke failed')));
    button('Revoke').click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Something went wrong');
    button('Revoke').click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/doctors/invitations/7');
    expect(root.textContent).toContain('revoked');
    expect(Array.from(root.querySelectorAll('button')).some(item => item.textContent?.trim() === 'Revoke')).toBe(false);
  });

  it('shows delivery outcomes and refreshes the invitation status', async () => {
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Delivery failed after 5 attempts. Check mail settings and resend.');
    api.get.mockImplementation((path: string) => of(path === '/doctors/invitations'
      ? [{ ...invitation, deliveryStatus: 'SENT' }] : []));
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Refresh delivery status')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Accepted by the mail server');
    expect(root.textContent).toContain('inbox delivery is not guaranteed');
  });

  it('shows a scheduled automatic retry', async () => {
    api.get.mockImplementation((path: string) => of(path === '/doctors/invitations'
      ? [{ ...invitation, deliveryStatus: 'QUEUED', deliveryAttempts: 2, nextAttemptAt: '2090-01-02T09:00:00Z' }]
      : []));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Attempts: 2 of 5');
    expect(fixture.nativeElement.textContent).toContain('Automatic retry after');
  });

  it.each([
    ['QUEUED', 'Delivery queued. Refresh for an update.'],
    ['UNKNOWN', 'Delivery unknown. If needed, resend; only the newest link works.'],
  ])('explains %s delivery', async (deliveryStatus, message) => {
    api.get.mockImplementation((path: string) => of(path === '/doctors/invitations'
      ? [{ ...invitation, deliveryStatus }] : []));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(message);
  });

  it('marks a queued delivery as unknown when its invitation is revoked', async () => {
    api.get.mockImplementation((path: string) => of(path === '/doctors/invitations'
      ? [{ ...invitation, deliveryStatus: 'QUEUED' }] : []));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Revoke')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Delivery unknown');
    expect(root.textContent).not.toContain('Delivery queued');
  });
});
