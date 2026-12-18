import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import CashMovements from './CashMovements';
import CashMovementModal from './CashMovementModal';
import { addCashMovementApi, getCashMovementsApi } from '../../services/cashRegisterApi';

vi.mock('../../services/cashRegisterApi', () => ({ addCashMovementApi: vi.fn(), getCashMovementsApi: vi.fn() }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });

it('shows nothing for a drawer without movements and the reasons when asked', async () => {
  const { container, rerender } = render(<CashMovements session={{ id: 1, cashIn: 0, cashOut: 0 }} />);
  expect(container.textContent).toBe('');

  getCashMovementsApi.mockResolvedValue([{ id: 5, type: 'OUT', amount: 4000, reason: 'Domicilio', createdAt: '2026-12-11T10:00:00' }]);
  rerender(<CashMovements session={{ id: 1, cashIn: 0, cashOut: 4000 }} />);
  fireEvent.click(screen.getByRole('button', { name: /Salidas/ }));

  expect(await screen.findByText(/Domicilio/)).toBeTruthy();
});

it('records a withdrawal only once it has a value and a reason', async () => {
  const onSaved = vi.fn();
  addCashMovementApi.mockResolvedValue({ id: 1 });
  render(<CashMovementModal onClose={() => {}} onSaved={onSaved} />);
  const save = screen.getByRole('button', { name: 'Registrar' });
  expect(save.disabled).toBe(true);

  fireEvent.change(screen.getByPlaceholderText('0'), { target: { value: '4000' } });
  fireEvent.change(screen.getByPlaceholderText(/domicilio/), { target: { value: ' Domicilio ' } });
  fireEvent.click(save);

  await waitFor(() => expect(onSaved).toHaveBeenCalledWith({ id: 1 }));
  expect(addCashMovementApi).toHaveBeenCalledWith({ type: 'OUT', amount: 4000, reason: 'Domicilio', category: '' });
});
