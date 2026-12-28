import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import TrackedProductsPanel from './TrackedProductsPanel';
import { getTrackedProductsRevenueApi } from '../../services/reportsApi';
import { getBrandingApi } from '../../services/settingsApi';
import { printProductReceipt, printTrackedProducts } from '../../utils/printTrackedProducts';
import { dayEnd, dayStart, isoDaysAgo } from '../../utils/format';

vi.mock('../../services/reportsApi', () => ({ getTrackedProductsRevenueApi: vi.fn() }));
vi.mock('../../services/settingsApi', () => ({ getBrandingApi: vi.fn() }));
vi.mock('../../utils/printTrackedProducts', () => ({
  printTrackedProducts: vi.fn(() => true), printProductReceipt: vi.fn(() => true),
}));
vi.mock('../../hooks/useModal', () => ({ default: () => ({ confirm: vi.fn(), notify: vi.fn() }) }));

const ROWS = [
  { productId: 1, productName: 'Volador', soldByWeight: false, quantitySold: 7, salesCount: 2,
    grossAmount: 7000, returnedAmount: 1000, netAmount: 6000 },
  { productId: 2, productName: 'Mango', soldByWeight: true, quantitySold: 1500, salesCount: 1,
    grossAmount: 4000, returnedAmount: 0, netAmount: 4000 },
];
const STORE = { businessName: 'Tienda Pepe' };

const show = async (rows) => {
  vi.mocked(getTrackedProductsRevenueApi).mockResolvedValue(rows);
  vi.mocked(getBrandingApi).mockResolvedValue(STORE);
  render(<TrackedProductsPanel />);
  await waitFor(() => expect(getTrackedProductsRevenueApi).toHaveBeenCalled());
};
const printButton = () => screen.getByRole('button', { name: /^Imprimir tirilla$/ });

describe('TrackedProductsPanel', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('lists what each marked product generated in the last 7 days, with the total', async () => {
    await show(ROWS);
    expect(getTrackedProductsRevenueApi).toHaveBeenCalledWith(dayStart(isoDaysAgo(6)), dayEnd(isoDaysAgo(0)));
    expect(await screen.findByText('Volador')).toBeTruthy();
    expect(screen.getByText('Mango')).toBeTruthy();
    expect(screen.getByText('7 und')).toBeTruthy();
    expect(screen.getByText('1,5 kg')).toBeTruthy();
    expect(screen.getByText('$6.000')).toBeTruthy();
    expect(screen.getByTestId('tracked-total').textContent).toContain('$10.000');
    expect(screen.getByText(/No incluye lo vendido dentro de combos/)).toBeTruthy();
  });

  it('asks the report again with the range of the day when "Hoy" is pressed', async () => {
    await show(ROWS);
    fireEvent.click(screen.getByRole('button', { name: 'Hoy' }));
    const today = isoDaysAgo(0);
    await waitFor(() => expect(getTrackedProductsRevenueApi).toHaveBeenLastCalledWith(dayStart(today), dayEnd(today)));
  });

  it('prints the receipt with the rows, the range and the store', async () => {
    await show(ROWS);
    await screen.findByText('Volador');
    await waitFor(() => expect(getBrandingApi).toHaveBeenCalled());
    fireEvent.click(printButton());
    await waitFor(() => expect(printTrackedProducts).toHaveBeenCalledWith(
      ROWS, { from: isoDaysAgo(6), to: isoDaysAgo(0) }, STORE));
  });

  it('prints the receipt of one product from its row', async () => {
    await show(ROWS);
    await screen.findByText('Mango');
    await waitFor(() => expect(getBrandingApi).toHaveBeenCalled());
    fireEvent.click(screen.getByRole('button', { name: 'Imprimir tirilla de Mango' }));
    await waitFor(() => expect(printProductReceipt).toHaveBeenCalledWith(
      ROWS[1], { from: isoDaysAgo(6), to: isoDaysAgo(0) }, STORE));
    expect(printTrackedProducts).not.toHaveBeenCalled();
  });

  it('invites to mark products when none is marked, and cannot print', async () => {
    await show([]);
    expect(await screen.findByText('Aún no sigues ningún producto')).toBeTruthy();
    expect(printButton().disabled).toBe(true);
  });
});
