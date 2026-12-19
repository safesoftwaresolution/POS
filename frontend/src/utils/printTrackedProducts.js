import { formatDateTimeFull } from './format';
import { escapeHtml, money, printHtml, storeHeaderHtml, TICKET_CSS } from './printTicket';
import { quantityLabel, shortDate, summarizeTracked } from './trackedProducts';

/**
 * HTML de la tirilla (80 mm) de los productos seguidos en un rango de fechas: por producto lo vendido, las
 * devoluciones, lo generado, su cantidad, su parte del total y el promedio por venta; al final los totales y el que
 * más generó. `rows` es `TrackedProductRevenueDto[]`, `range` es `{ from, to }` en ISO yyyy-MM-dd y `store` la
 * identidad del local, igual que en el tiquete de venta.
 */
export function buildTrackedProductsHtml(rows, range, store, printedAt = new Date()) {
  const row = (label, value) => `<tr><td>${escapeHtml(label)}</td><td class="r">${value}</td></tr>`;
  const summary = summarizeTracked(rows);

  const products = summary.rows.map((r) => {
    const sales = Number(r.salesCount) || 0;
    const figures = [
      row(`Vendido (${sales} ${sales === 1 ? 'venta' : 'ventas'})`, money(r.grossAmount)),
      Number(r.returnedAmount) > 0 && row('Devoluciones', `-${money(r.returnedAmount)}`),
      row('Generado', `<b>${money(r.netAmount)}</b>`),
      sales > 0 && row('Promedio por venta', money(r.averagePerSale)),
    ].filter(Boolean).join('');
    return `<div class="item"><b>${escapeHtml(r.productName)}</b></div>
<div class="s">${escapeHtml(quantityLabel(r))} · ${r.share}% del total</div><table>${figures}</table>`;
  }).join('<hr>');

  const totals = [
    row('Total vendido', money(summary.totalGross)),
    summary.totalReturned > 0 && row('Total devoluciones', `-${money(summary.totalReturned)}`),
  ].filter(Boolean).join('');

  return `<!doctype html><html><head><meta charset="utf-8"><title>Ventas por producto</title>
<style>${TICKET_CSS}</style></head>
<body>${storeHeaderHtml(store)}<hr><h2>Ventas por producto</h2>
<table>${row('Desde', escapeHtml(shortDate(range?.from)))}${row('Hasta', escapeHtml(shortDate(range?.to)))}</table><hr>
${products}<hr>
<table>${totals}</table>
<div class="sec">TOTAL GENERADO</div><div class="grand">${money(summary.totalNet)}</div>
${summary.best ? `<div class="c s">Más vendido: ${escapeHtml(summary.best.productName)}</div>`
    : '<div class="c s">Sin ventas en el período</div>'}<hr>
<div class="c s">No incluye lo vendido dentro de combos</div>
<div class="c s">Impreso: ${escapeHtml(formatDateTimeFull(printedAt))}</div>
</body></html>`;
}

/** Imprime la tirilla ya armada. Devuelve false si no se pudo preparar la impresión. */
export function printTrackedProducts(rows, range, store) {
  return printHtml(buildTrackedProductsHtml(rows, range, store));
}

/**
 * HTML de la tirilla (80 mm) de un solo producto seguido (`TrackedProductRevenueDto`) en un rango de fechas: cantidad,
 * ventas, vendido, devoluciones, lo generado en grande, el promedio por venta y el precio promedio por unidad (o por
 * kilo si se vende por peso). Sin ventas, lo dice y omite los promedios.
 */
export function buildProductReceiptHtml(product, range, store, printedAt = new Date()) {
  const row = (label, value) => `<tr><td>${escapeHtml(label)}</td><td class="r">${value}</td></tr>`;
  const sales = Number(product.salesCount) || 0;
  const net = Number(product.netAmount) || 0;
  const quantity = Number(product.quantitySold) || 0;
  const perUnit = product.soldByWeight ? quantity / 1000 : quantity;

  const figures = [
    row('Cantidad', escapeHtml(quantityLabel(product))),
    row('Ventas', escapeHtml(sales)),
    row('Vendido', money(product.grossAmount)),
    Number(product.returnedAmount) > 0 && row('Devoluciones', `-${money(product.returnedAmount)}`),
  ].filter(Boolean).join('');

  const averages = [
    sales > 0 && row('Promedio por venta', money(Math.round(net / sales))),
    perUnit > 0 && row(`Precio promedio por ${product.soldByWeight ? 'kg' : 'und'}`, money(Math.round(net / perUnit))),
  ].filter(Boolean).join('');

  return `<!doctype html><html><head><meta charset="utf-8"><title>${escapeHtml(product.productName)}</title>
<style>${TICKET_CSS}</style></head>
<body>${storeHeaderHtml(store)}<hr><h2>Ventas del producto</h2>
<div class="c"><b>${escapeHtml(product.productName)}</b></div>
<table>${row('Desde', escapeHtml(shortDate(range?.from)))}${row('Hasta', escapeHtml(shortDate(range?.to)))}</table><hr>
<table>${figures}</table>
<div class="sec">GENERADO</div><div class="grand">${money(net)}</div>
${averages ? `<table>${averages}</table>` : '<div class="c s">Sin ventas en el período</div>'}<hr>
<div class="c s">No incluye lo vendido dentro de combos</div>
<div class="c s">Impreso: ${escapeHtml(formatDateTimeFull(printedAt))}</div>
</body></html>`;
}

/** Imprime la tirilla de un producto. Devuelve false si no se pudo preparar la impresión. */
export function printProductReceipt(product, range, store) {
  return printHtml(buildProductReceiptHtml(product, range, store));
}
