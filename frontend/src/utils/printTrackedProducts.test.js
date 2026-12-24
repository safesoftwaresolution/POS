import { describe, expect, it } from 'vitest';
import { buildProductReceiptHtml, buildTrackedProductsHtml } from './printTrackedProducts';
import { quantityLabel, summarizeTracked } from './trackedProducts';

const ROWS = [
  { productId: 1, productName: 'Volador', soldByWeight: false, quantitySold: 7, salesCount: 2,
    grossAmount: 7000, returnedAmount: 1000, netAmount: 6000,
    payments: [{ method: 'CASH', salesCount: 1, amount: 4000 }, { method: 'NEQUI', salesCount: 1, amount: 2000 }],
    presentations: [{ name: 'Caja x20', quantity: 3 }, { name: null, quantity: 1 }] },
  { productId: 2, productName: 'Mango <fresco>', soldByWeight: true, quantitySold: 1500, salesCount: 1,
    grossAmount: 4000, returnedAmount: 0, netAmount: 4000 },
  { productId: 3, productName: 'Chicle', soldByWeight: false, quantitySold: 0, salesCount: 0,
    grossAmount: 0, returnedAmount: 0, netAmount: 0 },
];

const text = (html) => html.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');

describe('summarizeTracked', () => {
  it('adds the net, the share of each product, the average per sale and the best product', () => {
    const summary = summarizeTracked(ROWS);
    expect(summary.totalNet).toBe(10000);
    expect(summary.totalGross).toBe(11000);
    expect(summary.totalReturned).toBe(1000);
    expect(summary.best.productName).toBe('Volador');
    expect(summary.rows[0].share).toBe(60);
    expect(summary.rows[0].averagePerSale).toBe(3000);
    expect(summary.rows[2].share).toBe(0);
    expect(summary.rows[2].averagePerSale).toBe(0);
  });

  it('has no best product when nothing was sold', () => {
    const summary = summarizeTracked([ROWS[2]]);
    expect(summary.totalNet).toBe(0);
    expect(summary.best).toBeNull();
    expect(summary.rows[0].share).toBe(0);
  });
});

describe('quantityLabel', () => {
  it('shows units, or kilos for a product sold by weight', () => {
    expect(quantityLabel(ROWS[0])).toBe('7 und');
    expect(quantityLabel(ROWS[1])).toBe('1,5 kg');
  });
});

describe('buildTrackedProductsHtml', () => {
  it('prints the range, each product with its figures and the totals', () => {
    const html = buildTrackedProductsHtml(ROWS, { from: '2026-10-01', to: '2026-10-31' }, { businessName: 'Tienda Pepe' },
      new Date(2026, 9, 31, 18, 0));
    const out = text(html);
    expect(out).toContain('Tienda Pepe');
    expect(out).toContain('Ventas por producto');
    expect(out).toContain('Desde 01/10/2026');
    expect(out).toContain('Hasta 31/10/2026');
    expect(out).toContain('Volador');
    expect(out).toContain('Vendido (2 ventas) $7.000');
    expect(out).toContain('Devoluciones -$1.000');
    expect(out).toContain('Generado $6.000');
    expect(out).toContain('7 und · 60% del total');
    expect(out).toContain('Promedio por venta $3.000');
    expect(out).toContain('1,5 kg · 40% del total');
    expect(out).toContain('Total vendido $11.000');
    expect(out).toContain('Total devoluciones -$1.000');
    expect(out).toContain('TOTAL GENERADO $10.000');
    expect(out).toContain('Más vendido: Volador');
    expect(out).toContain('Efectivo (1) $4.000');
    expect(out).toContain('Nequi (1) $2.000');
    expect(out).toContain('No incluye lo vendido dentro de combos');
  });

  it('escapes product names and leaves out returns when there were none', () => {
    const html = buildTrackedProductsHtml([ROWS[1]], { from: '2026-10-01', to: '2026-10-01' }, null);
    expect(html).toContain('Mango &lt;fresco&gt;');
    expect(html).not.toContain('<fresco>');
    expect(text(html)).not.toContain('Devoluciones');
  });

  it('says when there were no sales of the marked products', () => {
    const out = text(buildTrackedProductsHtml([ROWS[2]], { from: '2026-10-01', to: '2026-10-01' }, null));
    expect(out).toContain('Sin ventas en el período');
    expect(out).not.toContain('Más vendido');
  });
});

describe('buildProductReceiptHtml', () => {
  it('prints one product with its figures, the average per sale and the average price per unit', () => {
    const out = text(buildProductReceiptHtml(ROWS[0], { from: '2026-10-01', to: '2026-10-31' }, { businessName: 'Tienda Pepe' },
      new Date(2026, 9, 31, 18, 0)));
    expect(out).toContain('Tienda Pepe');
    expect(out).toContain('Ventas del producto');
    expect(out).toContain('Volador');
    expect(out).toContain('Desde 01/10/2026');
    expect(out).toContain('Hasta 31/10/2026');
    expect(out).toContain('Cantidad 7 und');
    expect(out).toContain('Ventas 2');
    expect(out).toContain('Vendido $7.000');
    expect(out).toContain('Devoluciones -$1.000');
    expect(out).toContain('GENERADO $6.000');
    expect(out).toContain('Promedio por venta $3.000');
    expect(out).toContain('Precio promedio por und $857');
    expect(out).toContain('No incluye lo vendido dentro de combos');
    expect(out).not.toContain('Mango');
  });

  it('details what was generated with each payment method', () => {
    const out = text(buildProductReceiptHtml(ROWS[0], { from: '2026-10-01', to: '2026-10-31' }, null));
    expect(out).toContain('POR MEDIO DE PAGO');
    expect(out).toContain('Efectivo (1) $4.000');
    expect(out).toContain('Nequi (1) $2.000');
    expect(out.indexOf('Efectivo')).toBeLessThan(out.indexOf('Nequi'));
  });

  it('details how many of each presentation were sold, loose units last', () => {
    const out = text(buildProductReceiptHtml(ROWS[0], { from: '2026-10-01', to: '2026-10-31' }, null));
    expect(out).toContain('POR PRESENTACIÓN');
    expect(out).toContain('Caja x20 3');
    expect(out).toContain('Sueltas 1');
    expect(text(buildProductReceiptHtml(ROWS[1], { from: '2026-10-01', to: '2026-10-01' }, null)))
      .not.toContain('POR PRESENTACIÓN');
  });

  it('leaves out the payment section when there are no payments', () => {
    expect(text(buildProductReceiptHtml(ROWS[1], { from: '2026-10-01', to: '2026-10-01' }, null)))
      .not.toContain('POR MEDIO DE PAGO');
  });

  it('gives the average price per kilo for a product sold by weight and escapes its name', () => {
    const html = buildProductReceiptHtml(ROWS[1], { from: '2026-10-01', to: '2026-10-01' }, null);
    expect(html).toContain('Mango &lt;fresco&gt;');
    expect(text(html)).toContain('Cantidad 1,5 kg');
    expect(text(html)).toContain('Precio promedio por kg $2.667');
    expect(text(html)).not.toContain('Devoluciones');
  });

  it('says when the product had no sales and leaves out the averages', () => {
    const out = text(buildProductReceiptHtml(ROWS[2], { from: '2026-10-01', to: '2026-10-01' }, null));
    expect(out).toContain('Sin ventas en el período');
    expect(out).not.toContain('Promedio por venta');
    expect(out).not.toContain('Precio promedio');
  });
});
