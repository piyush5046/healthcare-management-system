import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { NotificationPreferencesPage } from './notification-preferences.page';

describe('notification preferences page', () => {
  const api = { get: vi.fn(), put: vi.fn() };
  const defaults = { inApp24Hours: true, email24Hours: false, inApp1Hour: true, email1Hour: false };

  beforeEach(() => {
    api.get.mockReset();
    api.put.mockReset();
    TestBed.configureTestingModule({
      imports: [NotificationPreferencesPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('loads preferences and saves both reminder cadences', async () => {
    api.get.mockReturnValue(of(defaults));
    api.put.mockImplementation((_path: string, value: unknown) => of(value));
    const fixture = TestBed.createComponent(NotificationPreferencesPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    expect(fixture.componentInstance['preferences']).toEqual(defaults);
    const checkboxes = Array.from(root.querySelectorAll<HTMLInputElement>('input[type=checkbox]'));
    expect(checkboxes.map(input => input.checked)).toEqual([true, false, true, false]);
    checkboxes[0].click();
    checkboxes[1].click();
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/notification-preferences', {
      inApp24Hours: false, email24Hours: true, inApp1Hour: true, email1Hour: false,
    });
    expect(root.textContent).toContain('Notification preferences saved.');
  });

  it('does not show editable preferences when loading fails', async () => {
    api.get.mockReturnValue(throwError(() => new Error('offline')));
    const fixture = TestBed.createComponent(NotificationPreferencesPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Retry loading preferences');
    expect(root.querySelector('input[type=checkbox]')).toBeNull();
    expect(api.put).not.toHaveBeenCalled();
  });
});
