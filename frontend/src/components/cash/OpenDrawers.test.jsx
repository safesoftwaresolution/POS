import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import OpenDrawers from './OpenDrawers';
import { listCashSessionsApi } from '../../services/cashRegisterApi';

vi.mock('../../services/cashRegisterApi', () => ({ listCashSessionsApi: vi.fn() }));
vi.mock('../../hooks/usePermissions', () => ({ default: () => ({ isAdmin: true }) }));
afterEach(cleanup);

const drawer = (id, username, expectedCash) => ({
  id, username, expectedCash, openingFloat: 10000, openedAt: '2026-12-10T08:00:00', salesCount: 2,
  totalByPaymentMethod: {}, stale: false,
});

it('shows what each cashier holds now and the sum, whatever day they opened', async () => {
  listCashSessionsApi.mockResolvedValue({ content: [drawer(1, 'ana', 25000), drawer(2, 'luis', 40000)] });
  render(<OpenDrawers />);
  expect((await screen.findByLabelText('Caja de ana')).textContent).toContain('25.000');
  expect(screen.getByLabelText('Caja de luis').textContent).toContain('40.000');
  expect(screen.getByText(/65\.000/)).toBeTruthy();
  expect(listCashSessionsApi).toHaveBeenCalledWith({ status: 'OPEN', size: 100 });
});
