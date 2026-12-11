import { afterEach, describe, expect, it } from 'vitest';
import { readAutoPrint } from './useAutoPrintTicket';

describe('readAutoPrint', () => {
  afterEach(() => localStorage.clear());

  it('is on by default', () => {
    expect(readAutoPrint()).toBe(true);
  });

  it('respects a saved opt-out', () => {
    localStorage.setItem('pos_auto_print_ticket', 'false');
    expect(readAutoPrint()).toBe(false);
  });
});
