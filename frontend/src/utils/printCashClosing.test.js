import { afterEach, describe, expect, it, vi } from 'vitest';
import { buildCashClosingHtml, printSessionClosing } from './printCashClosing';
import { getCashClosingReportApi } from '../services/cashRegisterApi';
import { getBrandingApi } from '../services/settingsApi';

vi.mock('../services/cashRegisterApi', () => ({ getCashClosingReportApi: vi.fn() }));
vi.mock('../services/settingsApi', () => ({ getBrandingApi: vi.fn() }));

const REPORT = {
  sessionId: 42, username: 'ana', closedByUsername: 'ana', status: 'CLOSED',
  openedAt: '2026-12-17T07:00:00', closedAt: '2026-12-17T19:30:00',
  openingFloat: 400000, cashSales: 480000, cashCreditPayments: 20000, cashRefunds: 0, cashIn: 0, cashOut: 45000,
  expectedCash: 855000, countedCash: 850000, difference: -5000, note: 'Faltó para el gas', salesCount: 31,
  creditSales: 12000,
  nonCashPayments: [{ method: 'NEQUI', count: 3, amount: 45000 }, { method: 'TRANSFER', count: 2, amount: 80000 }],
  movements: [
    { id: 1, type: 'OUT', amount: 15000, reason: 'Hielo', createdAt: '2026-12-17T09:00:00' },
    { id: 2, type: 'OUT', amount: 30000, reason: 'Gas', createdAt: '2026-12-17T12:00:00' },
  ],
};

const text = (html) => html.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');

describe('buildCashClosingHtml', () => {
  it('prints the float, the cash received, the transfers with their count, the expenses and the cash to hand over', () => {
    const out = text(buildCashClosingHtml(REPORT, { businessName: 'Tienda Pepe' }));
    expect(out).toContain('Tienda Pepe');
    expect(out).toContain('Cierre de caja');
    expect(out).toContain('Caja #42');
    expect(out).toContain('Base (efectivo inicial) $400.000');
    expect(out).toContain('Ventas en efectivo $480.000');
    expect(out).toContain('Abonos en efectivo $20.000');
    expect(out).toContain('Total efectivo recibido $500.000');
    expect(out).toContain('Nequi (3) $45.000');
    expect(out).toContain('Transferencia (2) $80.000');
    expect(out).toContain('Total transferencias $125.000');
    expect(out).toContain('Vendido a fiado $12.000');
    expect(out).toContain('Hielo -$15.000');
    expect(out).toContain('Gas -$30.000');
    expect(out).toContain('Total gastos -$45.000');
    expect(out).toContain('EFECTIVO A ENTREGAR $855.000');
    expect(out).toContain('Efectivo contado $850.000');
    expect(out).toContain('Faltante $5.000');
    expect(out).toContain('Faltó para el gas');
    expect(buildCashClosingHtml(REPORT, null)).toContain('<div class="grand">$855.000</div>');
  });

  it('names who closed only when it was not the cashier', () => {
    expect(text(buildCashClosingHtml(REPORT, null))).not.toContain('Cerró');
    expect(text(buildCashClosingHtml({ ...REPORT, closedByUsername: 'jefe' }, null))).toContain('Cerró jefe');
  });

  it('lists money put in with the cash received and says when there were no transfers or expenses', () => {
    const out = text(buildCashClosingHtml({
      ...REPORT, cashRefunds: 2000, cashIn: 10000, cashOut: 0, nonCashPayments: [], creditSales: 0, difference: 0,
      movements: [{ id: 3, type: 'IN', amount: 10000, reason: 'Sencillo', createdAt: '2026-12-17T08:00:00' }],
    }, null));
    expect(out).toContain('Devoluciones -$2.000');
    expect(out).toContain('Entrada: Sencillo $10.000');
    expect(out).toContain('Total efectivo recibido $508.000');
    expect(out).toContain('Sin transferencias');
    expect(out).toContain('Sin gastos');
    expect(out).toContain('Cuadra');
    expect(out).not.toContain('fiado');
  });

  it('escapes the reasons and the note', () => {
    const html = buildCashClosingHtml({ ...REPORT, note: '<b>x</b>', movements: [
      { id: 1, type: 'OUT', amount: 100, reason: '<script>', createdAt: null }] }, null);
    expect(html).toContain('&lt;script&gt;');
    expect(html).toContain('&lt;b&gt;x&lt;/b&gt;');
    expect(html).not.toContain('<script>');
  });
});

describe('printSessionClosing', () => {
  afterEach(() => vi.restoreAllMocks());

  it('reads the report and the store and prints them', async () => {
    vi.mocked(getCashClosingReportApi).mockResolvedValue(REPORT);
    vi.mocked(getBrandingApi).mockResolvedValue({ businessName: 'Tienda Pepe' });
    const win = { document: { open: vi.fn(), write: vi.fn(), close: vi.fn(), images: [] }, focus: vi.fn(), print: vi.fn() };
    const append = document.body.appendChild.bind(document.body);
    vi.spyOn(document.body, 'appendChild').mockImplementation((node) => {
      Object.defineProperty(node, 'contentWindow', { value: win });
      return append(node);
    });

    expect(await printSessionClosing(42)).toBe(true);
    expect(getCashClosingReportApi).toHaveBeenCalledWith(42);
    expect(win.document.write.mock.calls[0][0]).toContain('Tienda Pepe');
    expect(win.print).toHaveBeenCalled();
  });

  it('answers false when the report cannot be read', async () => {
    vi.mocked(getCashClosingReportApi).mockRejectedValue(new Error('offline'));
    vi.mocked(getBrandingApi).mockResolvedValue(null);
    expect(await printSessionClosing(42)).toBe(false);
  });
});
