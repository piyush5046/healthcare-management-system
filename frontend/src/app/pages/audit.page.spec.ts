import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuditEventPage } from '../core/models';
import { AuditPage } from './audit.page';

describe('admin audit events', () => {
  const api = { get: vi.fn() };
  const firstPage: AuditEventPage = {
    content: [{
      id: 1, actorId: 41, action: 'MEDICAL_HISTORY_READ', resourceType: 'PATIENT_MEDICAL_HISTORY',
      resourceId: 7, createdAt: '2027-01-01T10:00:00Z',
    }],
    page: 0,
    size: 25,
    totalElements: 26,
    totalPages: 2,
  };

  beforeEach(() => {
    api.get.mockReset().mockReturnValue(of(firstPage));
    TestBed.configureTestingModule({
      imports: [AuditPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('searches by audit metadata and pages the matching events', async () => {
    const fixture = TestBed.createComponent(AuditPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.get).toHaveBeenCalledWith('/audit-events?page=0&size=25');

    const root: HTMLElement = fixture.nativeElement;
    root.querySelector<HTMLInputElement>('input[name="actorId"]')!.value = '41';
    root.querySelector<HTMLInputElement>('input[name="action"]')!.value = 'medical_history_read';
    root.querySelector<HTMLInputElement>('input[name="resourceType"]')!.value = 'patient_medical_history';
    root.querySelector<HTMLInputElement>('input[name="resourceId"]')!.value = '7';
    root.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit', {
      bubbles: true, cancelable: true,
    }));
    await fixture.whenStable();
    fixture.detectChanges();

    const searchPath = api.get.mock.calls.at(-1)![0] as string;
    const searchParams = new URLSearchParams(searchPath.split('?')[1]);
    expect(searchParams.get('actorId')).toBe('41');
    expect(searchParams.get('action')).toBe('medical_history_read');
    expect(searchParams.get('resourceType')).toBe('patient_medical_history');
    expect(searchParams.get('resourceId')).toBe('7');
    expect(searchParams.get('page')).toBe('0');

    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Next')!.click();
    await fixture.whenStable();
    expect(api.get.mock.calls.at(-1)![0]).toContain('page=1');
  });
});
