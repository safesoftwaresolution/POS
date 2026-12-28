import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import ActivityBento from './ActivityBento';
import { isoDaysAgo } from '../../utils/format';
import { getActivityDayApi, getUserActivityApi } from '../../services/backoffice/activityApi';

vi.mock('../../services/backoffice/activityApi', () => ({
  getActivityDayApi: vi.fn(), getUserActivityApi: vi.fn(),
}));

const day = {
  date: '2026-12-11', salesCount: 3, salesAmount: 6700, refundsAmount: 300,
  stores: [{
    storeId: 4, name: 'Tienda Norte', salesCount: 3, salesAmount: 6700, refundsAmount: 300,
    users: [{
      userId: 9, fullName: 'Ana Perez', username: 'ana', role: 'SELLER', salesCount: 3, salesAmount: 6700,
      refundsAmount: 300, actions: 5,
    }],
  }],
};

beforeEach(() => {
  vi.clearAllMocks();
  getActivityDayApi.mockResolvedValue(day);
  getUserActivityApi.mockResolvedValue([
    { at: '2026-12-11T09:30:00', type: 'SALE', reference: 'F-1', detail: '2 x Camisa', amount: 1000, difference: null, paymentMethod: 'NEQUI' },
    { at: '2026-12-11T20:00:00', type: 'CASH_CLOSE', reference: null, detail: null, amount: 1400, difference: -50, paymentMethod: null },
  ]);
});
afterEach(cleanup);

it('shows today by default and what each store sold', async () => {
  render(<ActivityBento />);
  expect(await screen.findByText('Tienda Norte')).toBeTruthy();
  expect(getActivityDayApi).toHaveBeenCalledWith(isoDaysAgo(0));
  expect(screen.getAllByText('$6.700').length).toBeGreaterThan(0);
  expect(screen.queryByText('Ana Perez')).toBeNull();
});

it('asks for the chosen day', async () => {
  render(<ActivityBento />);
  await screen.findByText('Tienda Norte');
  fireEvent.change(screen.getByLabelText('Fecha'), { target: { value: '2026-12-01' } });
  await vi.waitFor(() => expect(getActivityDayApi).toHaveBeenCalledWith('2026-12-01'));
});

it('opens a store and then what a person did', async () => {
  render(<ActivityBento />);
  fireEvent.click(await screen.findByRole('button', { name: /Tienda Norte/ }));
  fireEvent.click(screen.getByRole('button', { name: /Ana Perez/ }));

  expect(await screen.findByText('2 x Camisa')).toBeTruthy();
  expect(getUserActivityApi).toHaveBeenCalledWith(4, 9, isoDaysAgo(0));
  expect(screen.getByText('Venta')).toBeTruthy();
  expect(screen.getByText('F-1')).toBeTruthy();
  expect(screen.getByText('Nequi')).toBeTruthy();
  expect(screen.getByText('Cierre de caja')).toBeTruthy();
  expect(screen.getByText(/Diferencia/)).toBeTruthy();
});

it('says so when nothing happened that day', async () => {
  getActivityDayApi.mockResolvedValue({ date: '2026-12-11', salesCount: 0, salesAmount: 0, refundsAmount: 0, stores: [] });
  render(<ActivityBento />);
  expect(await screen.findByText('Sin movimientos ese día')).toBeTruthy();
});
