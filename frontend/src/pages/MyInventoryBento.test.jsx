import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import MyInventoryBento from './MyInventoryBento';
import { getBusinessInventoryApi, registerBranchMovementApi, updateBranchPricesApi } from '../services/businessApi';

const state = vi.hoisted(() => ({ business: null }));
vi.mock('../services/businessApi', () => ({ getBusinessInventoryApi: vi.fn(), registerBranchMovementApi: vi.fn(), updateBranchPricesApi: vi.fn() }));
vi.mock('../hooks/useBusiness', () => ({ default: () => ({ business: state.business, loading: false }) }));

const item = (productId, storeName, name, quantityAvailable) => ({
  storeId: productId, storeName, productId, internalCode: `C-${productId}`, barcode: null, name,
  quantityAvailable, minStock: 5, purchasePrice: 1200, salePrice: 2000,
});

beforeEach(() => {
  vi.clearAllMocks();
  state.business = { id: 7, name: 'Mi Negocio', branches: [{ storeId: 1, name: 'Centro' }, { storeId: 2, name: 'Norte' }] };
  getBusinessInventoryApi.mockResolvedValue({
    items: [item(1, 'Centro', 'Arroz', 2), item(2, 'Norte', 'Café', 40)], page: 0, size: 50, total: 2,
  });
});
afterEach(cleanup);

it('lists the products of every branch and marks the low stock', async () => {
  render(<MyInventoryBento />);
  expect(await screen.findByText('Arroz')).toBeTruthy();
  expect(screen.getByText('Café')).toBeTruthy();
  expect(screen.getByText('2 · bajo')).toBeTruthy();
  expect(getBusinessInventoryApi).toHaveBeenCalledWith({ q: '', storeId: '', page: 0 });
});

it('asks the server again when a branch is chosen', async () => {
  render(<MyInventoryBento />);
  await screen.findByText('Arroz');
  fireEvent.change(screen.getByLabelText('Sucursal'), { target: { value: '2' } });
  await waitFor(() => expect(getBusinessInventoryApi).toHaveBeenLastCalledWith({ q: '', storeId: '2', page: 0 }));
});

it('explains itself to a store without branches and asks for nothing', () => {
  state.business = null;
  render(<MyInventoryBento />);
  expect(screen.getByText('Tu local no tiene sucursales')).toBeTruthy();
  expect(getBusinessInventoryApi).not.toHaveBeenCalled();
});

it('saves the prices of the branch of the row, never under the cost', async () => {
  updateBranchPricesApi.mockResolvedValue(null);
  render(<MyInventoryBento />);
  await screen.findByText('Arroz');
  fireEvent.click(screen.getAllByRole('button', { name: 'Precio' })[1]);
  const sale = screen.getByLabelText('Precio de venta');
  fireEvent.change(sale, { target: { value: '1000' } });
  expect(screen.getByRole('button', { name: 'Guardar' }).disabled).toBe(true);
  fireEvent.change(sale, { target: { value: '2500' } });
  fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
  await waitFor(() => expect(updateBranchPricesApi).toHaveBeenCalledWith(
    { storeId: 2, productId: 2, purchasePrice: 1200, salePrice: 2500 }));
  await waitFor(() => expect(getBusinessInventoryApi).toHaveBeenCalledTimes(2));
  expect(screen.queryByRole('dialog')).toBeNull();
});

it('registers a movement in the branch of the row and reloads the list', async () => {
  registerBranchMovementApi.mockResolvedValue({});
  render(<MyInventoryBento />);
  await screen.findByText('Arroz');
  fireEvent.click(screen.getAllByRole('button', { name: 'Ajustar' })[1]);
  fireEvent.change(screen.getByLabelText('Cantidad (unidades)'), { target: { value: '5' } });
  fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
  await waitFor(() => expect(registerBranchMovementApi).toHaveBeenCalledWith(
    { storeId: 2, productId: 2, movementType: 'ENTRY', quantity: 5, reason: null }));
  await waitFor(() => expect(getBusinessInventoryApi).toHaveBeenCalledTimes(2));
  expect(screen.queryByRole('dialog')).toBeNull();
});
