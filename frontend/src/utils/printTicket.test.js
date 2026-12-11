import { afterEach, describe, expect, it, vi } from 'vitest';
import { printSaleTicket, saleToTicket } from './printTicket';

const SALE = { number: 'FAC-1', createdAt: '2026-03-15T10:30:00', customerName: 'Consumidor final', total: 1000, items: [] };

// Marco oculto simulado: jsdom no imprime, así que se le pone una ventana falsa al iframe que crea printSaleTicket.
const fakeFrameWindow = (images = []) => {
  const win = { document: { open: vi.fn(), write: vi.fn(), close: vi.fn(), images }, focus: vi.fn(), print: vi.fn() };
  const append = document.body.appendChild.bind(document.body);
  vi.spyOn(document.body, 'appendChild').mockImplementation((node) => {
    Object.defineProperty(node, 'contentWindow', { value: win });
    return append(node);
  });
  return win;
};

const print = (sale, store) => {
  const win = fakeFrameWindow();
  printSaleTicket(sale, store);
  return win.document.write.mock.calls[0][0];
};

describe('saleToTicket', () => {
  const HISTORY_SALE = {
    id: 9, invoiceNumber: 'FAC-9', createdAt: '2026-03-15T10:30:00', customerName: null, totalAmount: 8000,
    cashChange: 2000, discountAmount: 500, paymentMethod: 'CASH', sellerUsername: 'maria',
    items: [{ productName: 'Arroz', quantity: 2, unitPrice: 4250 }],
  };

  it('maps a history sale to the ticket shape', () => {
    expect(saleToTicket(HISTORY_SALE)).toEqual({
      number: 'FAC-9', createdAt: '2026-03-15T10:30:00', customerName: 'Cliente General', cashier: 'maria',
      items: [{ name: 'Arroz', quantity: 2, unitPrice: 4250 }], discount: 500, total: 8000,
      payments: [{ label: 'Efectivo', amount: 8000 }], change: 2000, onCredit: false,
    });
  });

  it('lists each part of a mixed payment', () => {
    const ticket = saleToTicket({ ...HISTORY_SALE, paymentMethod: 'MIXED', payments: [
      { paymentMethod: 'CASH', amount: 5000 }, { paymentMethod: 'NEQUI', amount: 3000 }] });
    expect(ticket.payments).toEqual([{ label: 'Efectivo', amount: 5000 }, { label: 'Nequi', amount: 3000 }]);
  });

  it('marks a credit sale and lists no payment', () => {
    const ticket = saleToTicket({ ...HISTORY_SALE, paymentMethod: 'CREDIT', cashChange: null });
    expect(ticket.onCredit).toBe(true);
    expect(ticket.payments).toEqual([]);
    expect(ticket.change).toBe(0);
  });
});

describe('printSaleTicket', () => {
  afterEach(() => vi.restoreAllMocks());

  it('prints the store name, tax id and sale date', () => {
    const html = print(SALE, { businessName: 'Tienda <Pepe>', taxId: '900123-1' });
    expect(html).toContain('Tienda &lt;Pepe&gt;');
    expect(html).toContain('NIT: 900123-1');
    expect(html).toContain('2026');
  });

  it('removes the browser header and footer and sizes the page to the 80 mm roll', () => {
    const html = print(SALE, null);
    expect(html).toContain('@page{size:80mm auto;margin:0}');
  });

  it('prints the store logo when there is one', () => {
    const html = print(SALE, { businessName: 'Tienda', logoUrl: 'https://cdn.test/logo.png' });
    expect(html).toContain('<img class="logo" src="https://cdn.test/logo.png"');
  });

  it('waits for the logo to load before printing', () => {
    const logo = { complete: false };
    const win = fakeFrameWindow([logo]);
    printSaleTicket(SALE, { logoUrl: 'https://cdn.test/logo.png' });
    expect(win.print).not.toHaveBeenCalled();
    logo.onload();
    logo.onerror(); // only the first event prints
    expect(win.print).toHaveBeenCalledTimes(1);
  });

  it('prints without opening any window, so the browser cannot block it', () => {
    const open = vi.spyOn(window, 'open');
    const win = fakeFrameWindow();
    expect(printSaleTicket(SALE, null)).toBe(true);
    expect(win.print).toHaveBeenCalledTimes(1);
    expect(open).not.toHaveBeenCalled();
  });

  it('prints who served the sale', () => {
    const html = print({ ...SALE, cashier: 'María <Pérez>' }, null);
    expect(html).toContain('Atendió: María &lt;Pérez&gt;');
  });

  it('omits the lines it has no data for', () => {
    const html = print({ ...SALE, createdAt: undefined }, null);
    expect(html).not.toContain('NIT');
    expect(html).not.toContain('Fecha');
    expect(html).not.toContain('Atendió');
    expect(html).toContain('Venta FAC-1');
  });
});
