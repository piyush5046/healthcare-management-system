import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { FhirBundle } from '../core/models';
import { ExternalFhirSharePage } from './external-fhir-share.page';

describe('external FHIR share page', () => {
  const api = { post: vi.fn() };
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
    api.post.mockReset().mockReturnValue(of(bundle));
    TestBed.configureTestingModule({
      imports: [ExternalFhirSharePage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  afterEach(() => {
    window.history.replaceState(null, '', '/');
    vi.restoreAllMocks();
  });

  it('sends the link secret with the authenticated request and removes it from browser history', async () => {
    const fixture = TestBed.createComponent(ExternalFhirSharePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledOnce();
    const [path, body, headers] = api.post.mock.calls[0];
    expect(path).toBe('/external/fhir-shares/access');
    expect(body).toEqual({});
    expect(headers.get('X-FHIR-Share-Token')).toBe(shareToken);
    expect(headers).toBeInstanceOf(HttpHeaders);
    expect(window.location.href).not.toContain(shareToken);
    expect(window.history.state.fhirShareToken).toBeNull();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Download FHIR R4 JSON');
  });

  it('uses the share token carried through the login redirect', async () => {
    window.history.replaceState({ fhirShareToken: shareToken }, '', '/shared/fhir');

    const fixture = TestBed.createComponent(ExternalFhirSharePage);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(api.post.mock.calls[0][2].get('X-FHIR-Share-Token')).toBe(shareToken);
  });

  it('explains that the selected doctor account is required when the account does not match', async () => {
    api.post.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403, statusText: 'Forbidden' })));
    const fixture = TestBed.createComponent(ExternalFhirSharePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent)
      .toContain('restricted to the email-verified doctor account selected by the patient');
  });
});
