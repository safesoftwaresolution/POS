import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import SellerReceiptButton from './SellerReceiptButton';
import { getTodayTrackedProductsApi } from '../../services/reportsApi';
import { printTrackedProducts } from '../../utils/printTrackedProducts';
import { isoDaysAgo } from '../../utils/format';

const notify = vi.fn();
vi.mock('../../services/reportsApi', () => ({ getTodayTrackedProductsApi: vi.fn() }));
vi.mock('../../utils/printTrackedProducts', () => ({ printTrackedProducts: vi.fn(() => true) }));
vi.mock('../../hooks/useModal', () => ({ default: () => ({ notify }) }));

const ROWS = [{ productId: 1, productName: 'Volador' }];
const STORE = { businessName: 'Tienda Pepe' };
const click = () => {
  render(<SellerReceiptButton store={STORE} />);
  fireEvent.click(screen.getByRole('button', { name: 'Imprimir tirilla' }));
};

describe('SellerReceiptButton', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('prints today without asking for products or dates', async () => {
    vi.mocked(getTodayTrackedProductsApi).mockResolvedValue(ROWS);
    click();
    const today = isoDaysAgo(0);
    await waitFor(() => expect(printTrackedProducts).toHaveBeenCalledWith(ROWS, { from: today, to: today }, STORE));
    expect(screen.queryByText('Volador')).toBeNull();
    expect(notify).not.toHaveBeenCalled();
  });

  it('says so when the administrator has not marked any product', async () => {
    vi.mocked(getTodayTrackedProductsApi).mockResolvedValue([]);
    click();
    await waitFor(() => expect(notify).toHaveBeenCalled());
    expect(printTrackedProducts).not.toHaveBeenCalled();
  });

  it('says so when the report cannot be loaded', async () => {
    vi.mocked(getTodayTrackedProductsApi).mockRejectedValue(new Error('down'));
    click();
    await waitFor(() => expect(notify).toHaveBeenCalled());
    expect(printTrackedProducts).not.toHaveBeenCalled();
  });
});
