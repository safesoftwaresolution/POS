import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import DailySummaryPanel from './DailySummaryPanel';
import { getDailySalesReportApi } from '../../services/reportsApi';
import { printSalesSummary } from '../../utils/printSalesSummary';

vi.mock('../../services/reportsApi', () => ({ getDailySalesReportApi: vi.fn() }));
vi.mock('../../utils/printSalesSummary', () => ({ printSalesSummary: vi.fn(() => true) }));
vi.mock('../../hooks/useModal', () => ({ default: () => ({ confirm: vi.fn(), notify: vi.fn() }) }));

const REPORT = {
  dateFrom: '2026-12-30', dateTo: '2026-12-31', salesCount: 3, totalSold: 35000, totalReturned: 3000, netTotal: 32000,
  totalByPaymentMethod: { CASH: 35000 },
  days: [
    { date: '2026-12-30', salesCount: 2, totalSold: 15000, totalReturned: 0, netTotal: 15000 },
    { date: '2026-12-31', salesCount: 1, totalSold: 20000, totalReturned: 3000, netTotal: 17000 },
  ],
};
const STORE = { businessName: 'Tienda Pepe' };

describe('DailySummaryPanel', () => {
  afterEach(() => { cleanup(); vi.clearAllMocks(); });

  it('shows the total of the whole range, each day and prints the consolidated receipt', async () => {
    vi.mocked(getDailySalesReportApi).mockResolvedValue(REPORT);
    render(<DailySummaryPanel dateFrom="2026-12-30" dateTo="2026-12-31" store={STORE} />);

    await waitFor(() => expect(screen.getByTestId('period-total').textContent).toBe('$32.000'));
    expect(getDailySalesReportApi).toHaveBeenCalledWith('2026-12-30', '2026-12-31');
    expect(screen.getByRole('row', { name: /30\/12\/2026 2 \$15\.000/ })).toBeTruthy();
    expect(screen.getByRole('row', { name: /31\/12\/2026 1 \$17\.000/ })).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Imprimir consolidado' }));
    expect(printSalesSummary).toHaveBeenCalledWith(REPORT, STORE);
  });

  it('shows each payment method with its amount and share of what was sold', async () => {
    vi.mocked(getDailySalesReportApi).mockResolvedValue({
      ...REPORT, totalByPaymentMethod: { CASH: 26250, NEQUI: 8750 },
    });
    render(<DailySummaryPanel dateFrom="2026-12-30" dateTo="2026-12-31" store={STORE} />);

    const items = await screen.findAllByRole('listitem');
    expect(items.map((li) => li.textContent)).toEqual(['Efectivo75%$26.250', 'Nequi25%$8.750']);
  });

  it('does not let an empty period be printed', async () => {
    vi.mocked(getDailySalesReportApi).mockResolvedValue({
      ...REPORT, salesCount: 0, totalSold: 0, totalReturned: 0, netTotal: 0, totalByPaymentMethod: {}, days: [],
    });
    render(<DailySummaryPanel dateFrom="2026-12-30" dateTo="2026-12-31" store={STORE} />);

    await waitFor(() => expect(screen.getByTestId('period-total').textContent).toBe('$0'));
    expect(screen.getByRole('button', { name: 'Imprimir consolidado' }).disabled).toBe(true);
  });
});
