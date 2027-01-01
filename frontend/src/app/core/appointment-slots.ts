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

export function formatLocalSlot(slot: string, timezone = localTimeZone()): string {
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'short', year: 'numeric', month: 'short', day: 'numeric',
    hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZoneName: 'shortOffset', timeZone: timezone,
  }).format(new Date(slot));
}

export function dateInTimezone(instant: Date, timezone: string): string {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: timezone, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(instant);
  const value = (type: Intl.DateTimeFormatPartTypes) => parts.find(part => part.type === type)?.value;
  const year = value('year');
  const month = value('month');
  const day = value('day');
  if (!year || !month || !day) throw new Error('Unable to determine doctor-local date');
  return `${year.padStart(4, '0')}-${month}-${day}`;
}

export function localSlots(api: ApiService, doctorId: number, date: string, doctorTimezone: string): Observable<string[]> {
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

  const firstDate = dateInTimezone(start, doctorTimezone);
  const lastDate = dateInTimezone(end, doctorTimezone);
  const [firstYear, firstMonth, firstDay] = firstDate.split('-').map(Number);
  const [lastYear, lastMonth, lastDay] = lastDate.split('-').map(Number);
  const dates: string[] = [];
  const currentDate = new Date(Date.UTC(firstYear, firstMonth - 1, firstDay));
  const last = Date.UTC(lastYear, lastMonth - 1, lastDay);
  while (currentDate.getTime() <= last) {
    if (currentDate.getUTCFullYear() > 9998) throw new RangeError('Local date is out of range');
    dates.push(currentDate.toISOString().slice(0, 10));
    currentDate.setUTCDate(currentDate.getUTCDate() + 1);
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
