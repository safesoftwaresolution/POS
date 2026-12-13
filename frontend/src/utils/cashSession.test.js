import { describe, expect, it } from 'vitest';
import { closeNeedsNote, describeDifference, isForgottenSession } from './cashSession';

const money = (n) => `$${n}`;

describe('describeDifference', () => {
  it('says nothing while nothing has been counted', () => {
    expect(describeDifference(null, money)).toBeNull();
    expect(describeDifference('', money)).toBeNull();
    expect(describeDifference(undefined, money)).toBeNull();
  });

  it('reads zero as balanced, negative as missing and positive as extra', () => {
    expect(describeDifference(0, money)).toEqual({ tone: 'success', text: 'La caja cuadra exactamente.' });
    expect(describeDifference(-2000, money)).toEqual({ tone: 'danger', text: 'Faltan $2000 en caja.' });
    expect(describeDifference(500, money)).toEqual({ tone: 'warning', text: 'Sobran $500 en caja.' });
  });
});

describe('closeNeedsNote', () => {
  it('only asks for a note when there is a difference and the note is blank', () => {
    expect(closeNeedsNote(0, '')).toBe(false);
    expect(closeNeedsNote(-100, '   ')).toBe(true);
    expect(closeNeedsNote(-100, 'se perdió un vuelto')).toBe(false);
    expect(closeNeedsNote(null, '')).toBe(false);
  });
});

describe('isForgottenSession', () => {
  const opened = (openedAt) => ({ openedAt });

  it('flags a session opened on an earlier day and more than 12 hours ago', () => {
    expect(isForgottenSession(opened('2026-12-12T08:00:00'), new Date('2026-12-13T08:00:00'))).toBe(true);
  });

  it('leaves a night shift that crossed midnight alone', () => {
    expect(isForgottenSession(opened('2026-12-12T20:00:00'), new Date('2026-12-13T02:00:00'))).toBe(false);
  });

  it('leaves a long shift of the same day alone', () => {
    expect(isForgottenSession(opened('2026-12-13T06:00:00'), new Date('2026-12-13T22:00:00'))).toBe(false);
  });

  it('is false without a session', () => {
    expect(isForgottenSession(null)).toBe(false);
  });
});
