import { afterEach, describe, expect, it, vi } from 'vitest';
import { printSaleTicket } from './printTicket';

const SALE = { number: 'FAC-1', createdAt: '2026-03-15T10:30:00', customerName: 'Consumidor final', total: 1000, items: [] };

const print = (sale, store) => {
  const win = { document: { write: vi.fn(), close: vi.fn() }, focus: vi.fn(), print: vi.fn(), close: vi.fn() };
  vi.spyOn(window, 'open').mockReturnValue(win);
  printSaleTicket(sale, store);
  return win.document.write.mock.calls[0][0];
};

describe('printSaleTicket', () => {
  afterEach(() => vi.restoreAllMocks());

  it('prints the store name, tax id and sale date', () => {
    const html = print(SALE, { businessName: 'Tienda <Pepe>', taxId: '900123-1' });
    expect(html).toContain('Tienda &lt;Pepe&gt;');
    expect(html).toContain('NIT: 900123-1');
    expect(html).toContain('2026');
  });

  it('omits the lines it has no data for', () => {
    const html = print({ ...SALE, createdAt: undefined }, null);
    expect(html).not.toContain('NIT');
    expect(html).not.toContain('Fecha');
    expect(html).toContain('Venta FAC-1');
  });
});
