import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import CashSessionBar from './CashSessionBar';
import useCashSession from '../../hooks/useCashSession';
import { closeCashSessionApi } from '../../services/cashRegisterApi';

vi.mock('../../hooks/useCashSession', () => ({ default: vi.fn() }));
vi.mock('../../services/cashRegisterApi', () => ({
  closeCashSessionApi: vi.fn(), forceCloseCashSessionApi: vi.fn(), openCashSessionApi: vi.fn(),
  addCashMovementApi: vi.fn(),
}));
vi.mock('../../utils/printCashClosing', () => ({ printSessionClosing: vi.fn().mockResolvedValue(true) }));

const reload = vi.fn();
const session = (openedAt) => ({ id: 7, openedAt, expectedCash: 50000 });
const clickInDialog = (name) => fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name }));
const show = (value) => {
  vi.mocked(useCashSession).mockReturnValue({ session: value, loading: false, reload });
  return render(<MemoryRouter><CashSessionBar /></MemoryRouter>);
};

describe('CashSessionBar with a session left open', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-13T09:00:00'));
  });
  afterEach(() => { cleanup(); vi.useRealTimers(); vi.clearAllMocks(); });

  it('reminds the cashier to close the register of an earlier day', () => {
    show(session('2026-12-12T08:00:00'));
    expect(screen.getByRole('dialog').textContent).toContain('No has cerrado la caja');
  });

  it('says nothing for a session opened today', () => {
    show(session('2026-12-13T08:00:00'));
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('lets the cashier keep selling and leaves the warning in the bar', () => {
    show(session('2026-12-12T08:00:00'));
    fireEvent.click(screen.getByRole('button', { name: 'Seguir vendiendo' }));
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.getByText(/Caja sin cerrar desde/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Cerrar caja' }));
    expect(screen.getByRole('dialog').textContent).toContain('Cerrar mi caja');
  });

  it('closes the old register and then offers to open the new one', async () => {
    vi.mocked(closeCashSessionApi).mockResolvedValue({ id: 7 });
    show(session('2026-12-12T08:00:00'));
    clickInDialog('Cerrar caja');
    fireEvent.change(screen.getByPlaceholderText('Total contado en el cajón'), { target: { value: '50000' } });
    clickInDialog('Cerrar caja');
    await waitFor(() => expect(screen.getByRole('dialog').textContent).toContain('Abrir'));
    expect(closeCashSessionApi).toHaveBeenCalledWith(7, { countedCash: 50000, note: '' });
    expect(reload).toHaveBeenCalled();
  });
});
