import { forkJoin, map, Observable } from 'rxjs';
import { ApiService } from './api.service';

export function localDate(date: Date): string {
  const year = String(date.getFullYear()).padStart(4, '0');
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function localTimeZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone;
}

export function formatLocalSlot(slot: string): string {
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'short', year: 'numeric', month: 'short', day: 'numeric',
    hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZoneName: 'shortOffset',
  }).format(new Date(slot));
}

export function localSlots(api: ApiService, doctorId: number, date: string): Observable<string[]> {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date);
  if (!match) throw new RangeError('Invalid local date');
  const year = Number(match[1]);
  const month = Number(match[2]) - 1;
  const day = Number(match[3]);
  const start = new Date(year, month, day);
  const end = new Date(year, month, day + 1);
  if (year < 1000 || year > 9998 || localDate(start) !== date || end.getTime() <= start.getTime()) {
    throw new RangeError('Invalid local date');
  }

  const dates: string[] = [];
  const utcDay = new Date(Date.UTC(start.getUTCFullYear(), start.getUTCMonth(), start.getUTCDate()));
  while (utcDay.getTime() < end.getTime()) {
    if (utcDay.getUTCFullYear() > 9998) throw new RangeError('Local date is out of range');
    dates.push(utcDay.toISOString().slice(0, 10));
    utcDay.setUTCDate(utcDay.getUTCDate() + 1);
  }
  return forkJoin(dates.map(utcDate =>
    api.get<string[]>(`/doctors/${doctorId}/slots?date=${encodeURIComponent(utcDate)}`),
  )).pipe(map(groups => {
    const slots = new Map<number, string>();
    for (const slot of groups.flat()) {
      const time = new Date(slot).getTime();
      if (!Number.isFinite(time)) throw new Error('Invalid slot returned by server');
      if (time >= start.getTime() && time < end.getTime()) slots.set(time, slot);
    }
    return [...slots.entries()].sort(([a], [b]) => a - b).map(([, slot]) => slot);
  }));
}
