import { formatDateTimeFull, paymentLabel } from './format';
import { escapeHtml, money, printHtml, storeHeaderHtml, TICKET_CSS } from './printTicket';
import { shortDate } from './trackedProducts';

/**
 * 80 mm consolidated receipt of a date range (`DailySalesReportDto`): one line per day with movement, totals by
 * payment method and the grand total. It never lists the sales, so a busy day does not use up the roll.
 */
export function buildSalesSummaryHtml(report, store, printedAt = new Date()) {
  const row = (label, value) => `<tr><td>${escapeHtml(label)}</td><td class="r">${value}</td></tr>`;
  const days = (report.days || [])
    .map((d) => row(`${shortDate(d.date)} (${Number(d.salesCount) || 0})`, money(d.netTotal)))
    .join('');
  const methods = Object.entries(report.totalByPaymentMethod || {})
    .map(([method, amount]) => row(paymentLabel(method), money(amount)))
    .join('');
  const totals = [
    row('Ventas', escapeHtml(Number(report.salesCount) || 0)),
    row('Total vendido', money(report.totalSold)),
    Number(report.totalReturned) > 0 && row('Devoluciones', `-${money(report.totalReturned)}`),
  ].filter(Boolean).join('');

  return `<!doctype html><html><head><meta charset="utf-8"><title>Consolidado de ventas</title>
<style>${TICKET_CSS}</style></head>
<body>${storeHeaderHtml(store)}<hr><h2>Consolidado de ventas</h2>
<table>${row('Desde', escapeHtml(shortDate(report.dateFrom)))}${row('Hasta', escapeHtml(shortDate(report.dateTo)))}</table><hr>
<div class="sec">POR DÍA (ventas)</div><table>${days}</table><hr>
<div class="sec">POR MEDIO DE PAGO</div><table>${methods}</table><hr>
<table>${totals}</table>
<div class="sec">TOTAL NETO</div><div class="grand">${money(report.netTotal)}</div><hr>
<div class="c s">Impreso: ${escapeHtml(formatDateTimeFull(printedAt))}</div>
</body></html>`;
}

/** Prints the consolidated receipt. Returns false if printing could not be prepared. */
export function printSalesSummary(report, store) {
  return printHtml(buildSalesSummaryHtml(report, store));
}
