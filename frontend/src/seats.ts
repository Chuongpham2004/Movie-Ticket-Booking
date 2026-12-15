import type { Seat } from './types';

export interface SeatRow { label: string; seats: Seat[] }

/** Groups seats by row letter, rows in order and seats by number. */
export function toRows(seats: Seat[]): SeatRow[] {
  const rows = new Map<string, Seat[]>();
  for (const seat of seats) {
    const label = seat.label.replace(/\d+$/, '');
    rows.set(label, [...(rows.get(label) ?? []), seat]);
  }
  return [...rows.entries()]
    .sort(([a], [b]) => a.length - b.length || a.localeCompare(b))
    .map(([label, row]) => ({ label, seats: row.sort((x, y) => seatNumber(x) - seatNumber(y)) }));
}

export function seatNumber(seat: Seat): number {
  return Number(seat.label.match(/\d+$/)?.[0] ?? 0);
}

export const MAX_SEATS = 8;

/** Adds or removes a seat, refusing taken seats and more than eight. */
export function toggle(selected: string[], seat: Seat): string[] {
  if (selected.includes(seat.seatId)) return selected.filter((id) => id !== seat.seatId);
  if (!seat.available || selected.length >= MAX_SEATS) return selected;
  return [...selected, seat.seatId];
}
