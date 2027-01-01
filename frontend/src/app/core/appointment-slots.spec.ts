import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of, throwError } from 'rxjs';
import { ApiService } from './api.service';
import { formatLocalSlot, localDate, localSlots } from './appointment-slots';

describe('local appointment slots', () => {
  const api = { get: vi.fn() };

  beforeEach(() => {
    api.get.mockReset();
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: api }] });
  });
  afterEach(() => vi.unstubAllEnvs());

  it('combines UTC days for a local date, filters boundaries, sorts and deduplicates', async () => {
    vi.stubEnv('TZ', 'America/New_York');
    api.get.mockImplementation((path: string) => path.endsWith('2027-01-01')
      ? of(['2027-01-01T04:30:00Z', '2027-01-01T05:00:00Z', '2027-01-02T04:30:00Z'])
      : of(['2027-01-02T05:00:00Z', '2027-01-02T04:30:00Z']));
    const result = await firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2027-01-01', 'UTC'));
    expect(api.get.mock.calls.map(([path]) => path)).toEqual([
      '/doctors/3/slots?date=2027-01-01', '/doctors/3/slots?date=2027-01-02',
    ]);
    expect(result).toEqual(['2027-01-01T05:00:00Z', '2027-01-02T04:30:00Z']);
    expect(localDate(new Date('2027-01-01T01:00:00Z'))).toBe('2026-12-31');
  });

  it('includes the preceding UTC date for a positive-offset time zone', async () => {
    vi.stubEnv('TZ', 'Asia/Kolkata');
    api.get.mockReturnValue(of(['2026-12-31T18:30:00Z', '2027-01-01T18:00:00Z', '2027-01-01T18:30:00Z']));
    expect(await firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2027-01-01', 'UTC'))).toEqual([
      '2026-12-31T18:30:00Z', '2027-01-01T18:00:00Z',
    ]);
    expect(api.get.mock.calls.map(([path]) => path)).toEqual([
      '/doctors/3/slots?date=2026-12-31', '/doctors/3/slots?date=2027-01-01',
    ]);
  });

  it('queries the doctor local dates covering the patient local date', async () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    api.get.mockImplementation((path: string) => path.endsWith('2090-01-02')
      ? of(['2090-01-02T08:30:00Z']) : of([]));
    const result = await firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2090-01-02', 'Asia/Kolkata'));
    expect(api.get.mock.calls.map(([path]) => path)).toEqual([
      '/doctors/3/slots?date=2090-01-02', '/doctors/3/slots?date=2090-01-03',
    ]);
    expect(result).toEqual(['2090-01-02T08:30:00Z']);
  });

  it('distinguishes repeated times and handles the short daylight-saving day', async () => {
    vi.stubEnv('TZ', 'America/New_York');
    const first = '2027-11-07T05:30:00Z';
    const second = '2027-11-07T06:30:00Z';
    api.get.mockReturnValue(of([second, first]));
    expect(await firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2027-11-07', 'UTC'))).toEqual([first, second]);
    expect(formatLocalSlot(first)).toContain('01:30 GMT-4');
    expect(formatLocalSlot(second)).toContain('01:30 GMT-5');
    api.get.mockReturnValue(of(['2027-03-14T06:30:00Z', '2027-03-14T07:30:00Z', '2027-03-15T04:00:00Z']));
    const spring = await firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2027-03-14', 'UTC'));
    expect(spring).toEqual(['2027-03-14T06:30:00Z', '2027-03-14T07:30:00Z']);
    expect(formatLocalSlot(spring[0])).toContain('01:30 GMT-5');
    expect(formatLocalSlot(spring[1])).toContain('03:30 GMT-4');
  });

  it('fails rather than showing partial availability when a UTC-day request fails', async () => {
    vi.stubEnv('TZ', 'America/New_York');
    api.get.mockImplementation((path: string) => path.endsWith('2027-01-01')
      ? of(['2027-01-01T10:00:00Z']) : throwError(() => new Error('offline')));
    await expect(firstValueFrom(localSlots(TestBed.inject(ApiService), 3, '2027-01-01', 'UTC'))).rejects.toThrow('offline');
  });

  it('rejects invalid and nonexistent local dates', () => {
    vi.stubEnv('TZ', 'Pacific/Apia');
    expect(() => localSlots(TestBed.inject(ApiService), 3, '2011-12-30', 'UTC')).toThrow(RangeError);
    expect(() => localSlots(TestBed.inject(ApiService), 3, '2027-02-30', 'UTC')).toThrow(RangeError);
    expect(api.get).not.toHaveBeenCalled();
  });
});
