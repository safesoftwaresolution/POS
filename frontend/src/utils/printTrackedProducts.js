import { formatDateTimeFull, formatNumber, paymentLabel } from './format';
import { escapeHtml, money, printHtml, storeHeaderHtml, TICKET_CSS } from './printTicket';
import { quantityLabel, shortDate, summarizeTracked } from './trackedProducts';

/** Filas "Método (ventas) valor" de lo generado por un producto, del método que más generó al que menos. */
function paymentRows(product) {
  return (product.payments || [])
    .filter((p) => Number(p.amount) !== 0 || Number(p.salesCount) > 0)
    .map((p) => `<tr><td>${escapeHtml(paymentLabel(p.method))} (${escapeHtml(Number(p.salesCount) || 0)})</td>`
      + `<td class="r">${money(p.amount)}</td></tr>`)
    .join('');
}

/** Filas "Presentación cantidad": cuántas de cada una se vendieron; la unidad suelta (sin nombre) va como "Sueltas". */
function presentationRows(product) {
  return (product.presentations || [])
    .filter((p) => Number(p.quantity) !== 0)
    .map((p) => `<tr><td>${escapeHtml(p.name || 'Sueltas')}</td><td class="r">${escapeHtml(formatNumber(p.quantity))}</td></tr>`)
    .join('');
}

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
    const byMethod = paymentRows(r);
    const byPresentation = presentationRows(r);
    return `<div class="item"><b>${escapeHtml(r.productName)}</b></div>
<div class="s">${escapeHtml(quantityLabel(r))} · ${r.share}% del total</div>${
  byPresentation ? `<table>${byPresentation}</table>` : ''}<table>${figures}</table>${
  byMethod ? `<div class="s">Por medio de pago</div><table>${byMethod}</table>` : ''}`;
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
  const byMethod = paymentRows(product);
  const byPresentation = presentationRows(product);

  return `<!doctype html><html><head><meta charset="utf-8"><title>${escapeHtml(product.productName)}</title>
<style>${TICKET_CSS}</style></head>
<body>${storeHeaderHtml(store)}<hr><h2>Ventas del producto</h2>
<div class="c"><b>${escapeHtml(product.productName)}</b></div>
<table>${row('Desde', escapeHtml(shortDate(range?.from)))}${row('Hasta', escapeHtml(shortDate(range?.to)))}</table><hr>
<table>${figures}</table>
<div class="sec">GENERADO</div><div class="grand">${money(net)}</div>
${averages ? `<table>${averages}</table>` : '<div class="c s">Sin ventas en el período</div>'}<hr>
${byPresentation ? `<div class="sec">POR PRESENTACIÓN</div><table>${byPresentation}</table><hr>` : ''}
${byMethod ? `<div class="sec">POR MEDIO DE PAGO</div><table>${byMethod}</table>
<div class="c s">Una venta mixta se reparte según lo pagado con cada medio</div><hr>` : ''}
<div class="c s">No incluye lo vendido dentro de combos</div>
<div class="c s">Impreso: ${escapeHtml(formatDateTimeFull(printedAt))}</div>
</body></html>`;
}

/** Imprime la tirilla de un producto. Devuelve false si no se pudo preparar la impresión. */
export function printProductReceipt(product, range, store) {
  return printHtml(buildProductReceiptHtml(product, range, store));
}
