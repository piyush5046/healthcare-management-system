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
    api.postWithoutAuth.mockReset().mockReturnValue(of(bundle));
    TestBed.configureTestingModule({
      imports: [ExternalFhirSharePage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  afterEach(() => {
    window.history.replaceState(null, '', '/');
    vi.restoreAllMocks();
  });

  it('sends the link secret in a header and removes it from browser history', async () => {
    const fixture = TestBed.createComponent(ExternalFhirSharePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.postWithoutAuth).toHaveBeenCalledOnce();
    const [path, body, headers] = api.postWithoutAuth.mock.calls[0];
    expect(path).toBe('/external/fhir-shares/access');
    expect(body).toEqual({});
    expect(headers.get('X-FHIR-Share-Token')).toBe(shareToken);
    expect(window.location.href).not.toContain(shareToken);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Download FHIR R4 JSON');
  });
});
