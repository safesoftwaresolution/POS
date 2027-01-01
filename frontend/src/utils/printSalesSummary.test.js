import { describe, expect, it } from 'vitest';
import { buildSalesSummaryHtml } from './printSalesSummary';

const REPORT = {
  dateFrom: '2026-12-30', dateTo: '2026-12-31', salesCount: 3, totalSold: 35000, totalReturned: 3000, netTotal: 32000,
  totalByPaymentMethod: { CASH: 25000, NEQUI: 10000 },
  days: [
    { date: '2026-12-30', salesCount: 2, totalSold: 15000, totalReturned: 0, netTotal: 15000 },
    { date: '2026-12-31', salesCount: 1, totalSold: 20000, totalReturned: 3000, netTotal: 17000 },
  ],
};

describe('buildSalesSummaryHtml', () => {
  it('prints one line per day, the payment methods and the totals', () => {
    const html = buildSalesSummaryHtml(REPORT, { businessName: 'Tienda <Pepe>' });
    const body = new DOMParser().parseFromString(html, 'text/html').body.textContent;

    expect(body).toContain('Tienda <Pepe>');
    expect(body).toContain('30/12/2026 (2)$15.000');
    expect(body).toContain('31/12/2026 (1)$17.000');
    expect(body).toContain('Efectivo$25.000');
    expect(body).toContain('Nequi$10.000');
    expect(body).toContain('Devoluciones-$3.000');
    expect(body).toContain('TOTAL NETO$32.000');
  });

  it('leaves out the returns line when there are none', () => {
    const html = buildSalesSummaryHtml({ ...REPORT, totalReturned: 0 }, null);
    expect(html).not.toContain('Devoluciones');
  });
});
