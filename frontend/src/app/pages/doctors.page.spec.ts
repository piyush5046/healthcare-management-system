import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, Subject } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { DoctorsPage } from './doctors.page';

describe('available appointment slots', () => {
  const api = { get: vi.fn(), post: vi.fn() };
  const doctors = [
    { id: 1, name: 'First Doctor', specialization: 'General' },
    { id: 2, name: 'Second Doctor', specialization: 'General' },
  ];

  beforeEach(() => {
    api.get.mockReset().mockImplementation((path: string) => path === '/doctors' ? of(doctors) : of(['2090-01-02T10:00:00Z']));
    api.post.mockReset().mockReturnValue(of({ id: 1 }));
    TestBed.configureTestingModule({
      imports: [DoctorsPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { account: signal({ role: 'PATIENT' }) } },
      ],
    });
  });

  it('books a displayed slot and refreshes the list', async () => {
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    root.querySelector<HTMLButtonElement>('.doctor-row button')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!;
    select.value = '2090-01-02T10:00:00Z';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/appointments', { doctorId: 1, startsAt: '2090-01-02T10:00:00Z' });
    expect(root.textContent).toContain('Appointment booked.');
    expect(api.get.mock.calls.filter(([path]) => path.startsWith('/doctors/1/slots'))).toHaveLength(2);
  });

  it('does not display stale slots when the doctor changes', async () => {
    const first = new Subject<string[]>();
    const second = new Subject<string[]>();
    api.get.mockImplementation((path: string) => path === '/doctors' ? of(doctors) : path.startsWith('/doctors/1/') ? first : second);
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const buttons = root.querySelectorAll<HTMLButtonElement>('.doctor-row button');
    buttons[0].click();
    buttons[1].click();
    second.next(['2090-01-02T11:00:00Z']);
    second.complete();
    await fixture.whenStable();
    first.next(['2090-01-02T10:00:00Z']);
    first.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!.textContent).toContain('11:00');
    expect(root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!.textContent).not.toContain('10:00');
  });
});
