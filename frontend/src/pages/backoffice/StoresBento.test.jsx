import React from 'react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import StoresBento from './StoresBento';
import { getBackofficeStoresApi, getStorePlanUsageApi } from '../../services/backoffice/storesApi';

vi.mock('../../services/backoffice/storesApi', () => ({
  getBackofficeMetricsApi: vi.fn().mockResolvedValue({}),
  getBackofficeStoresApi: vi.fn(),
  getBackofficeStoreCategoriesApi: vi.fn().mockResolvedValue([]),
  getPlansApi: vi.fn().mockResolvedValue([{ code: 'PRO', name: 'Negocio' }]),
  getStorePlanUsageApi: vi.fn(),
}));
vi.mock('../../hooks/useModal', () => ({ default: () => ({ notify: vi.fn() }) }));

const store = (id, name, status = 'ACTIVE') => ({ id, name, status, planCode: 'BASIC', email: `${id}@x.co` });
const usage = (storeId, mainStoreId = null) => ({
  storeId, planName: 'Negocio', activeUsers: 0, maxActiveUsers: 5, mainStoreId, mainStoreName: mainStoreId ? 'Padre' : null,
});
const open = () => render(<MemoryRouter><StoresBento /></MemoryRouter>);

beforeEach(() => {
  getBackofficeStoresApi.mockResolvedValue({ content: [store(1, 'Padre'), store(2, 'Norte')] });
  getStorePlanUsageApi.mockResolvedValue([usage(1), usage(2, 1)]);
});
afterEach(cleanup);

it('folds the branches under their main store until asked', async () => {
  open();
  const toggle = await screen.findByRole('button', { name: /Principal · 1 sucursal/ });
  expect(screen.queryByText('Norte')).toBeNull();

  fireEvent.click(toggle);

  expect(screen.getByText('Norte')).toBeTruthy();
  expect(screen.getByText('Negocio (heredado)')).toBeTruthy();
  expect(screen.getAllByRole('button', { name: 'Suscripción' })).toHaveLength(1);
});

it('shows a branch waiting for approval without asking', async () => {
  getBackofficeStoresApi.mockResolvedValue({ content: [store(1, 'Padre'), store(2, 'Norte', 'PENDING_VERIFICATION')] });
  open();

  await waitFor(() => expect(screen.getByText('Norte')).toBeTruthy());
  expect(screen.getByText(/1 por aprobar/)).toBeTruthy();
});

const editStore = async (name) => {
  const row = (await screen.findByText(name)).closest('tr');
  fireEvent.click(within(row).getByTitle('Editar local'));
};

it('copies the main store email into a branch being edited', async () => {
  open();
  fireEvent.click(await screen.findByRole('button', { name: /Principal · 1 sucursal/ }));
  await editStore('Norte');

  fireEvent.click(screen.getByRole('button', { name: 'Usar el correo del local principal' }));

  await waitFor(() => expect(screen.getByLabelText('Correo Electrónico:').value).toBe('1@x.co'));
});

it('does not offer the main store email when editing the main store', async () => {
  open();
  await editStore('Padre');

  expect(screen.queryByRole('button', { name: 'Usar el correo del local principal' })).toBeNull();
});
