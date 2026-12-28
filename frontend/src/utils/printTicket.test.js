import { afterEach, describe, expect, it, vi } from 'vitest';
import { buildTicketHtml, printSaleTicket, saleToTicket } from './printTicket';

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
    cashChange: 2000, cashReceived: 10000, sellerUsername: 'maria', discountAmount: 500, paymentMethod: 'CASH',
    items: [{ productName: 'Arroz', quantity: 2, unitPrice: 4250 }],
  };

  it('keeps the promotion a line was sold with and the normal price it replaced', () => {
    const sale = { ...HISTORY_SALE, items: [{ productName: 'Volador — Caja x20 (Preventa)', quantity: 2, unitPrice: 25000, promotionName: 'Preventa', regularUnitPrice: 30000 }] };
    expect(saleToTicket(sale).items[0]).toMatchObject({ promotionName: 'Preventa', regularUnitPrice: 30000 });
  });

  it('maps a history sale to the ticket shape', () => {
    expect(saleToTicket(HISTORY_SALE)).toEqual({
      number: 'FAC-9', createdAt: '2026-03-15T10:30:00', customerName: 'Cliente General', seller: 'maria',
      items: [{ name: 'Arroz', quantity: 2, unitPrice: 4250, promotionName: null, regularUnitPrice: null }], discount: 500, total: 8000,
      payments: [{ label: 'Efectivo', amount: 8000 }], received: 10000, change: 2000, onCredit: false, voided: false,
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

  it('prints the store contact data, the seller and the payment detail', () => {
    const html = print(
      { ...SALE, seller: 'maria', total: 9500, discount: 500, received: 10000, change: 500,
        items: [{ name: 'Arroz', quantity: 2, unitPrice: 5000 }], payments: [{ label: 'Efectivo', amount: 9500 }] },
      { businessName: 'Tienda', address: 'Calle 1 # 2-3', phone: '3001112233' },
    );
    for (const text of ['Calle 1 # 2-3', 'Tel: 3001112233', 'Atendido por: maria', 'Arroz', 'Subtotal', 'Descuento',
      'Efectivo recibido', 'Cambio', 'FORMA DE PAGO']) {
      expect(html).toContain(text);
    }
  });

  it('escapes the seller name', () => {
    expect(print({ ...SALE, seller: 'María <Pérez>' }, null)).toContain('María &lt;Pérez&gt;');
  });

  it('omits the lines it has no data for', () => {
    const html = print({ ...SALE, createdAt: undefined }, null);
    expect(html).not.toContain('NIT');
    expect(html).not.toContain('Fecha');
    expect(html).toContain('FAC-1');
    expect(html).not.toContain('Atendido por');
    expect(html).not.toContain('Tel:');
  });
});

describe('voided sales', () => {
  it('marks the ticket of a voided sale', () => {
    const html = buildTicketHtml(saleToTicket({ id: 1, totalAmount: 1000, voided: true }), null);
    expect(html).toContain('VENTA ANULADA');
  });

  it('leaves a normal ticket unmarked', () => {
    const html = buildTicketHtml(saleToTicket({ id: 1, totalAmount: 1000 }), null);
    expect(html).not.toContain('ANULADA');
  });
});

describe('ticket footer', () => {
  it('prints the default thanks when the store has no footer', () => {
    expect(buildTicketHtml(SALE, {})).toContain('¡Gracias por su compra!');
  });

  it('replaces the thanks with the store footer, escaped', () => {
    const html = buildTicketHtml(SALE, { ticketFooter: 'Esta factura cumple <b>Ley 1231</b>\nAtendido por' });
    expect(html).toContain('Esta factura cumple &lt;b&gt;Ley 1231&lt;/b&gt;\nAtendido por');
    expect(html).not.toContain('¡Gracias por su compra!');
  });
});

describe('served by line', () => {
  it('prints "Atendido por" with the seller above the footer', () => {
    const html = buildTicketHtml({ ...SALE, seller: 'MARTIN <T>' }, { ticketFooter: 'Legal' });
    expect(html).toContain('Atendido por: MARTIN &lt;T&gt;');
    expect(html.indexOf('Atendido por')).toBeLessThan(html.indexOf('Legal'));
  });

  it('omits it when the sale has no seller', () => {
    expect(buildTicketHtml(SALE, {})).not.toContain('Atendido por');
  });
});

describe('buildTicketHtml promotions', () => {
  const text = (html) => html.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');

  it('prints the promotion and the normal price under a line sold with one, and nothing under the others', () => {
    const html = buildTicketHtml({
      ...SALE, total: 50000,
      items: [
        { name: 'Volador — Caja x20', quantity: 2, unitPrice: 25000, promotionName: 'Preventa <dic>', regularUnitPrice: 30000 },
        { name: 'Arroz', quantity: 1, unitPrice: 1000 },
      ],
    }, null);
    expect(text(html)).toContain('Promo: Preventa &lt;dic&gt; (normal $30.000)');
    expect(html).toContain('Preventa &lt;dic&gt;');
    expect(text(html).match(/Promo:/g)).toHaveLength(1);
  });
});
