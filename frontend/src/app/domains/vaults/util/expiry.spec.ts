import { toDateInput, todayAsDateInput, untilEndOfDay } from './expiry';

describe('expiry', () => {
  it('turns a day into the end of that day, local time', () => {
    const iso = untilEndOfDay('2026-12-15');

    expect(iso).not.toBeNull();
    const end = new Date(iso as string);
    expect(end.getFullYear()).toBe(2026);
    expect(end.getMonth()).toBe(11);
    expect(end.getDate()).toBe(15);
    expect(end.getHours()).toBe(23);
    expect(end.getMinutes()).toBe(59);
  });

  it('gives null (no end) for an empty or invalid date', () => {
    expect(untilEndOfDay('')).toBeNull();
    expect(untilEndOfDay('not-a-date')).toBeNull();
  });

  it('shows a stored time limit as its day again, and nothing for no limit', () => {
    expect(toDateInput(untilEndOfDay('2026-12-15'))).toBe('2026-12-15');
    expect(toDateInput(null)).toBe('');
  });

  it('formats today for the date input', () => {
    expect(todayAsDateInput(new Date(2026, 0, 5))).toBe('2026-01-05');
  });
});
