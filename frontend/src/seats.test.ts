import { describe, expect, it } from 'vitest';
import { MAX_SEATS, toRows, toggle } from './seats';
import type { Seat } from './types';

const seat = (label: string, available = true): Seat => ({
  seatId: label,
  label,
  type: 'STANDARD',
  price: 90000,
  available,
});

describe('seats', () => {
  it('orders rows and numbers like the room', () => {
    const rows = toRows([seat('B2'), seat('A10'), seat('A2'), seat('B1'), seat('A1')]);
    expect(rows.map((r) => r.label)).toEqual(['A', 'B']);
    expect(rows[0].seats.map((s) => s.label)).toEqual(['A1', 'A2', 'A10']);
  });

  it('selects free seats, at most eight, and never taken ones', () => {
    expect(toggle([], seat('A1'))).toEqual(['A1']);
    expect(toggle(['A1'], seat('A1'))).toEqual([]);
    expect(toggle([], seat('A1', false))).toEqual([]);
    const full = Array.from({ length: MAX_SEATS }, (_, i) => `X${i}`);
    expect(toggle(full, seat('A1'))).toBe(full);
  });
});
