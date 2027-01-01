import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import SellerReceiptButton from './SellerReceiptButton';
import { getTodayTrackedProductsApi } from '../../services/reportsApi';
import { printProductReceipt, printTrackedProducts } from '../../utils/printTrackedProducts';
import { isoDaysAgo } from '../../utils/format';

const notify = vi.fn();
vi.mock('../../services/reportsApi', () => ({ getTodayTrackedProductsApi: vi.fn() }));
vi.mock('../../utils/printTrackedProducts', () => ({
  printTrackedProducts: vi.fn(() => true), printProductReceipt: vi.fn(() => true),
}));
vi.mock('../../hooks/useModal', () => ({ default: () => ({ notify }) }));

const ROWS = [
  { productId: 1, productName: 'Volador', netAmount: 6000 },
  { productId: 2, productName: 'Mango', netAmount: 4000 },
];
const STORE = { businessName: 'Tienda Pepe' };
const range = () => ({ from: isoDaysAgo(0), to: isoDaysAgo(0) });
const press = (name) => fireEvent.click(screen.getByRole('button', { name }));
const open = async (rows = ROWS) => {
  vi.mocked(getTodayTrackedProductsApi).mockResolvedValue(rows);
  render(<SellerReceiptButton store={STORE} />);
  press('Imprimir tirilla');
  if (rows.length) await screen.findByText('Volador');
  else await waitFor(() => expect(notify).toHaveBeenCalled());
};

describe('SellerReceiptButton', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('lists the marked products by name only, with no amounts', async () => {
    await open();
    expect(screen.getByText('Mango')).toBeTruthy();
    expect(screen.queryByText(/6\.000|4\.000/)).toBeNull();
  });

  it('prints today with every product', async () => {
    await open();
    press('Imprimir todos');
    await waitFor(() => expect(printTrackedProducts).toHaveBeenCalledWith(ROWS, range(), STORE));
    expect(printProductReceipt).not.toHaveBeenCalled();
  });

  it('prints today of one product, with the figures of the moment of printing', async () => {
    await open();
    const newer = { ...ROWS[1], netAmount: 9000 };
    vi.mocked(getTodayTrackedProductsApi).mockResolvedValue([ROWS[0], newer]);
    press('Imprimir tirilla de Mango');
    await waitFor(() => expect(printProductReceipt).toHaveBeenCalledWith(newer, range(), STORE));
    expect(printTrackedProducts).not.toHaveBeenCalled();
  });

  it('says so when the administrator has not marked any product', async () => {
    await open([]);
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(printTrackedProducts).not.toHaveBeenCalled();
  });

  it('says so when the report cannot be loaded', async () => {
    vi.mocked(getTodayTrackedProductsApi).mockRejectedValue(new Error('down'));
    render(<SellerReceiptButton store={STORE} />);
    press('Imprimir tirilla');
    await waitFor(() => expect(notify).toHaveBeenCalled());
    expect(screen.queryByRole('dialog')).toBeNull();
  });
});
