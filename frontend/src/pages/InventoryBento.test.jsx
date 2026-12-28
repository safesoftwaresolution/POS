import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import InventoryBento from './InventoryBento';
import { getAllProductsApi, updateMinStockApi } from '../services/productsApi';

const state = vi.hoisted(() => ({ role: 'SUPERVISOR' }));
vi.mock('../services/productsApi', () => ({ getAllProductsApi: vi.fn(), updateMinStockApi: vi.fn() }));
vi.mock('../services/suppliersApi', () => ({ getSuppliersApi: vi.fn().mockResolvedValue([]) }));
vi.mock('../services/purchaseImportsApi', () => ({ getPurchaseImportSettingsApi: vi.fn().mockRejectedValue(new Error('off')) }));
vi.mock('../hooks/useModal', () => ({ default: () => ({ alert: vi.fn(), confirm: vi.fn() }) }));
vi.mock('../hooks/usePermissions', async () => {
  const { permissionsFor } = await vi.importActual('../hooks/usePermissions');
  return { default: () => permissionsFor(state.role) };
});

const product = (id, name, quantityAvailable, minStock) => ({
  id, name, internalCode: `P-${id}`, salePrice: 2000, quantityAvailable, minStock,
});

beforeEach(() => {
  vi.clearAllMocks();
  // jsdom no implementa scrollTo (lo usa el selector de pestañas desplazable).
  Element.prototype.scrollTo = () => {};
  state.role = 'SUPERVISOR';
  getAllProductsApi.mockResolvedValue([product(1, 'Arroz', 12, 5), product(2, 'Café', 3, 0)]);
});
afterEach(cleanup);

const renderPage = () => render(<MemoryRouter><InventoryBento /></MemoryRouter>);
const rowOf = async (name) => (await screen.findByText(name)).closest('tr');

it('shows the minimum the server keeps, zero included', async () => {
  renderPage();
  const cafe = await rowOf('Café');
  expect(within(cafe).getByText('0')).toBeTruthy();
  expect(within(cafe).getByText('ÓPTIMO')).toBeTruthy();
  expect(within(await rowOf('Arroz')).getByText('ÓPTIMO')).toBeTruthy();
});

it('lets a store manager change the minimum from the row', async () => {
  updateMinStockApi.mockResolvedValue(product(1, 'Arroz', 12, 15));
  renderPage();
  await screen.findByText('Arroz');

  fireEvent.click(screen.getByRole('button', { name: 'Editar stock mínimo de Arroz' }));
  getAllProductsApi.mockResolvedValue([product(1, 'Arroz', 12, 15), product(2, 'Café', 3, 0)]);
  fireEvent.change(screen.getByLabelText(/Unidades mínimas/), { target: { value: '15' } });
  fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));

  await waitFor(() => expect(updateMinStockApi).toHaveBeenCalledWith(1, 15));
  const arroz = await rowOf('Arroz');
  await waitFor(() => expect(within(arroz).getByText('REABASTECER')).toBeTruthy());
  expect(within(arroz).getByText('15')).toBeTruthy();
});

it('does not offer the edit to a seller', async () => {
  state.role = 'SELLER';
  renderPage();
  await screen.findByText('Arroz');
  expect(screen.queryByRole('button', { name: /Editar stock mínimo/ })).toBeNull();
});
