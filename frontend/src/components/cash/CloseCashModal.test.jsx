import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import CloseCashModal from './CloseCashModal';
import { closeCashSessionApi } from '../../services/cashRegisterApi';
import { printSessionClosing } from '../../utils/printCashClosing';

vi.mock('../../services/cashRegisterApi', () => ({ closeCashSessionApi: vi.fn(), forceCloseCashSessionApi: vi.fn() }));
vi.mock('../../utils/printCashClosing', () => ({ printSessionClosing: vi.fn() }));

const closeWith = (counted) => {
  const onClosed = vi.fn();
  render(<CloseCashModal session={{ id: 7, expectedCash: 50000 }} onClose={vi.fn()} onClosed={onClosed} />);
  fireEvent.change(screen.getByPlaceholderText('Total contado en el cajón'), { target: { value: counted } });
  fireEvent.click(screen.getByRole('button', { name: 'Cerrar caja' }));
  return onClosed;
};

describe('CloseCashModal', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('prints the closing receipt of the session it just closed', async () => {
    vi.mocked(closeCashSessionApi).mockResolvedValue({ id: 7, status: 'CLOSED' });
    vi.mocked(printSessionClosing).mockResolvedValue(true);
    const onClosed = closeWith('50000');

    await waitFor(() => expect(onClosed).toHaveBeenCalledWith({ id: 7, status: 'CLOSED' }));
    expect(printSessionClosing).toHaveBeenCalledWith(7);
  });

  it('says the receipt did not print and still finishes the close', async () => {
    vi.mocked(closeCashSessionApi).mockResolvedValue({ id: 7, status: 'CLOSED' });
    vi.mocked(printSessionClosing).mockResolvedValue(false);
    const onClosed = closeWith('50000');

    await waitFor(() => expect(screen.getByText(/no se pudo imprimir la tirilla/)).toBeTruthy());
    expect(onClosed).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Listo' }));
    expect(onClosed).toHaveBeenCalledWith({ id: 7, status: 'CLOSED' });
  });

  it('prints nothing when the close fails', async () => {
    vi.mocked(closeCashSessionApi).mockRejectedValue(new Error('Hay una diferencia'));
    closeWith('50000');

    await waitFor(() => expect(screen.getByRole('alert').textContent).toContain('Hay una diferencia'));
    expect(printSessionClosing).not.toHaveBeenCalled();
  });
});
