import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { FhirBundle } from '../core/models';
import { ExternalFhirSharePage } from './external-fhir-share.page';

describe('external FHIR share page', () => {
  const api = { postWithoutAuth: vi.fn() };
  const shareToken = 'a'.repeat(43);
  const bundle: FhirBundle = {
    resourceType: 'Bundle',
    id: 'shared-bundle',
    type: 'collection',
    timestamp: '2027-01-02T10:00:00Z',
    entry: [],
  };

  beforeEach(() => {
    window.history.replaceState(null, '', `/shared/fhir#token=${shareToken}`);
    api.postWithoutAuth.mockReset().mockImplementation((path: string) => {
      if (path.endsWith('/challenge')) {
        return of({ sent: true, codeExpiresAt: '2027-01-02T10:10:00Z', resendAvailableAt: '2027-01-02T10:01:00Z' });
      }
      if (path.endsWith('/verify')) return of({ sessionToken: 'b'.repeat(43) });
      return of(bundle);
    });
    TestBed.configureTestingModule({
      imports: [ExternalFhirSharePage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  afterEach(() => {
    window.history.replaceState(null, '', '/');
    vi.restoreAllMocks();
  });

  it('requires an email code before opening the bundle and removes the link secret from history', async () => {
    const fixture = TestBed.createComponent(ExternalFhirSharePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.postWithoutAuth).toHaveBeenCalledTimes(1);
    expect(api.postWithoutAuth.mock.calls[0][0]).toBe('/external/fhir-shares/challenge');
    expect(api.postWithoutAuth.mock.calls[0][2].get('X-FHIR-Share-Token')).toBe(shareToken);
    expect(window.location.href).not.toContain(shareToken);

    const root: HTMLElement = fixture.nativeElement;
    const input = root.querySelector<HTMLInputElement>('input[name="verificationCode"]')!;
    input.value = '123456';
    input.dispatchEvent(new Event('input', { bubbles: true }));
    input.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const verifyButton = root.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    expect(verifyButton.disabled).toBe(false);
    root.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit', {
      bubbles: true, cancelable: true,
    }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.postWithoutAuth.mock.calls[1][0]).toBe('/external/fhir-shares/verify');
    expect(api.postWithoutAuth.mock.calls[1][1]).toEqual({ code: '123456' });
    expect(api.postWithoutAuth.mock.calls[1][2].get('X-FHIR-Share-Token')).toBe(shareToken);
    expect(api.postWithoutAuth.mock.calls[2][0]).toBe('/external/fhir-shares/access');
    expect(api.postWithoutAuth.mock.calls[2][2].get('X-FHIR-Share-Session')).toBe('b'.repeat(43));
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Download FHIR R4 JSON');
  });
});
