import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import ProductsBento from './ProductsBento';
import useAuth from '../hooks/useAuth';
import { getAllProductsApi, setRevenueTrackingApi } from '../services/productsApi';

vi.mock('../hooks/useAuth', () => ({ default: vi.fn() }));
vi.mock('../hooks/useModal', () => ({ default: () => ({ confirm: vi.fn(), notify: vi.fn() }) }));
vi.mock('../services/productsApi', () => ({
  getAllProductsApi: vi.fn(), createProductApi: vi.fn(), updateProductApi: vi.fn(), deleteProductApi: vi.fn(),
  changeProductStatusApi: vi.fn(), deleteStorageFileApi: vi.fn(), generateMissingBarcodesApi: vi.fn(),
  getProductPresentationsApi: vi.fn(async () => []), searchProductsApi: vi.fn(async () => []),
  setRevenueTrackingApi: vi.fn(async () => ({})),
}));
vi.mock('../services/categoriesApi', () => ({ getCategoriesApi: vi.fn(async () => []) }));
vi.mock('../services/subcategoriesApi', () => ({
  getSubcategoriesApi: vi.fn(async () => []), createSubcategoryApi: vi.fn(), updateSubcategoryApi: vi.fn(),
  deleteSubcategoryApi: vi.fn(),
}));
vi.mock('../services/suppliersApi', () => ({ getSuppliersApi: vi.fn(async () => []) }));

const product = { id: 1, name: 'Arroz 500g', barcode: '770', internalCode: 'P-1', quantityAvailable: 8, active: true };

const show = async (role, item = product) => {
  vi.mocked(useAuth).mockReturnValue({ user: { role } });
  vi.mocked(getAllProductsApi).mockResolvedValue([item]);
  render(<MemoryRouter><ProductsBento /></MemoryRouter>);
  await screen.findByText(item.name);
};
const quickAction = () => screen.queryByRole('button', { name: `Mover stock de ${product.name}` });

describe('ProductsBento quick stock movement', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('opens the stock modal with the product of the row for the administrator', async () => {
    await show('ADMINISTRATOR');
    fireEvent.click(quickAction());
    const dialog = screen.getByRole('dialog');
    expect(dialog.textContent).toContain('Mover stock');
    expect(dialog.textContent).toContain('Arroz 500g');
  });

  it.each(['SUPERVISOR', 'SELLER'])('is hidden from %s', async (role) => {
    await show(role);
    expect(quickAction()).toBeNull();
  });

  it('is hidden on an inactive product', async () => {
    await show('ADMINISTRATOR', { ...product, active: false });
    expect(quickAction()).toBeNull();
  });
});

describe('ProductsBento revenue tracking mark', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  const trackButton = () => screen.queryByRole('button', { name: `Ver total en Ventas de ${product.name}` });
  const untrackButton = () => screen.queryByRole('button', { name: `Dejar de ver total en Ventas de ${product.name}` });

  it('marks an unmarked product for the administrator and reloads the catalog', async () => {
    await show('ADMINISTRATOR');
    fireEvent.click(trackButton());
    await waitFor(() => expect(setRevenueTrackingApi).toHaveBeenCalledWith(1, true));
    await waitFor(() => expect(getAllProductsApi).toHaveBeenCalledTimes(2));
  });

  it('unmarks a marked product', async () => {
    await show('ADMINISTRATOR', { ...product, trackRevenue: true });
    fireEvent.click(untrackButton());
    await waitFor(() => expect(setRevenueTrackingApi).toHaveBeenCalledWith(1, false));
  });

  it.each(['SUPERVISOR', 'SELLER'])('is hidden from %s', async (role) => {
    await show(role, { ...product, trackRevenue: true });
    expect(trackButton()).toBeNull();
    expect(untrackButton()).toBeNull();
  });
});
