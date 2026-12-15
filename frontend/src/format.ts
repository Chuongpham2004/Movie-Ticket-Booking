// Times are shown in Vietnam time whatever the browser's time zone.
export const ZONE = 'Asia/Ho_Chi_Minh';

const money = new Intl.NumberFormat('vi-VN');
export function vnd(amount: number): string {
  return `${money.format(amount)} đ`;
}

const time = new Intl.DateTimeFormat('vi-VN', { timeZone: ZONE, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
export function clock(iso: string): string {
  return time.format(new Date(iso));
}

const day = new Intl.DateTimeFormat('vi-VN', { timeZone: ZONE, weekday: 'long', day: 'numeric', month: 'numeric' });
export function longDay(iso: string): string {
  return day.format(new Date(iso));
}

const parts = new Intl.DateTimeFormat('en-CA', { timeZone: ZONE, year: 'numeric', month: '2-digit', day: '2-digit' });
/** The calendar day in Vietnam, as YYYY-MM-DD. */
export function vnDate(at: Date): string {
  return parts.format(at);
}

/** The next n days in Vietnam, starting today. */
export function nextDays(n: number, from = new Date()): string[] {
  return Array.from({ length: n }, (_, i) => vnDate(new Date(from.getTime() + i * 86_400_000)));
}

const weekday = new Intl.DateTimeFormat('vi-VN', { timeZone: 'UTC', weekday: 'long' });
export function dayTab(date: string, today: string): { top: string; bottom: string } {
  const d = new Date(`${date}T00:00:00Z`);
  const [, m, dd] = date.split('-');
  return { top: date === today ? 'Hôm nay' : weekday.format(d), bottom: `${Number(dd)}/${Number(m)}` };
}

/** "2026-12-20" and "19:30" typed in Vietnam time, as an instant. */
export function vnInstant(date: string, hhmm: string): string {
  return new Date(`${date}T${hhmm}:00+07:00`).toISOString();
}

/** "2026-12-20" as "20/12/2026". */
export function releaseLabel(date: string): string {
  const [y, m, d] = date.split('-');
  return `${d}/${m}/${y}`;
}

export function minutesLabel(total: number): string {
  const h = Math.floor(total / 60);
  const m = total % 60;
  return h === 0 ? `${m} phút` : m === 0 ? `${h} giờ` : `${h} giờ ${m} phút`;
}

/** "4:05" for a countdown. */
export function countdown(ms: number): string {
  const s = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}

export const AGE_LABEL: Record<string, string> = {
  P: 'Mọi lứa tuổi',
  K: 'Dưới 13 tuổi cần người lớn đi cùng',
  T13: 'Từ 13 tuổi',
  T16: 'Từ 16 tuổi',
  T18: 'Từ 18 tuổi',
};

export const MAX_SEATS_TEXT = '8 ghế';

export const SEAT_TYPE_LABEL: Record<string, string> = {
  STANDARD: 'Thường',
  VIP: 'VIP',
  COUPLE: 'Ghế đôi',
};
