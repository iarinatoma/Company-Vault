/**
 * Helpers for time-limited access (spec 4.4, e.g. a contractor for 7 days). The date input gives
 * a day ("2026-12-15"); access then lasts until the end of that day in the user's time zone.
 */

/** "2026-12-15" → the end of that day (local time) as an ISO instant; '' or an invalid date → null (no end). */
export function untilEndOfDay(date: string): string | null {
  if (date === '') return null;
  const end = new Date(`${date}T23:59:59`);
  return Number.isNaN(end.getTime()) ? null : end.toISOString();
}

/** A stored time limit (ISO instant) → its day in local time as "YYYY-MM-DD" for the date input; null → ''. */
export function toDateInput(iso: string | null): string {
  if (iso === null) return '';
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? '' : todayAsDateInput(date);
}

/** Today in local time as "YYYY-MM-DD" — the earliest day the date input accepts. */
export function todayAsDateInput(now: Date = new Date()): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}
