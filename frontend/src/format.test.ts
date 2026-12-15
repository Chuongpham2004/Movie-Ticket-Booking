import { describe, expect, it } from 'vitest';
import { clock, countdown, dayTab, minutesLabel, nextDays, vnd, vnDate, vnInstant } from './format';

describe('format', () => {
  it('writes dong the Vietnamese way', () => {
    expect(vnd(210000)).toBe('210.000 đ');
  });

  it('uses Vietnam time whatever the browser says', () => {
    expect(clock('2099-01-01T12:00:00Z')).toBe('19:00');
    expect(vnDate(new Date('2099-01-01T17:30:00Z'))).toBe('2099-01-02');
  });

  it('turns a time typed in Vietnam into an instant', () => {
    expect(vnInstant('2099-01-02', '00:30')).toBe('2099-01-01T17:30:00.000Z');
  });

  it('lists days starting today in Vietnam', () => {
    expect(nextDays(3, new Date('2099-01-01T20:00:00Z'))).toEqual(['2099-01-02', '2099-01-03', '2099-01-04']);
    expect(dayTab('2099-01-02', '2099-01-02').top).toBe('Hôm nay');
    expect(dayTab('2099-01-03', '2099-01-02').bottom).toBe('3/1');
    expect(dayTab('2099-01-03', '2099-01-02').top.toLowerCase()).toBe('thứ bảy');
  });

  it('reads durations and countdowns', () => {
    expect(minutesLabel(124)).toBe('2 giờ 4 phút');
    expect(minutesLabel(45)).toBe('45 phút');
    expect(countdown(245_000)).toBe('4:05');
    expect(countdown(-5)).toBe('0:00');
  });
});
