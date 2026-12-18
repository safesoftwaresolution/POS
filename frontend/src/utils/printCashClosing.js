import { formatDateTimeFull, paymentLabel } from './format';
import { escapeHtml, money, printHtml, storeHeaderHtml, TICKET_CSS } from './printTicket';
import { getCashClosingReportApi } from '../services/cashRegisterApi';
import { getBrandingApi } from '../services/settingsApi';

const num = (value) => Number(value) || 0;

/**
 * HTML de la tirilla de cierre de caja (80 mm) a partir de `CashClosingReportDto`: base, efectivo recibido,
 * transferencias y otros medios con cuántos pagos hubo, gastos (salidas de la caja) y, en grande, el efectivo a
 * entregar. `store` es la identidad del local, igual que en el tiquete de venta.
 */
export function buildCashClosingHtml(report, store, printedAt = new Date()) {
  const row = (label, value, cls = '') => `<tr class="${cls}"><td>${escapeHtml(label)}</td><td class="r">${value}</td></tr>`;
  const note = (message) => `<tr><td colspan="2" class="c s">${escapeHtml(message)}</td></tr>`;
  const movements = report.movements || [];
  const moneyIn = movements.filter((m) => m.type === 'IN');
  const moneyOut = movements.filter((m) => m.type === 'OUT');

  const info = [
    row('Caja', `<b>#${escapeHtml(report.sessionId)}</b>`),
    row('Cajero', escapeHtml(report.username)),
    report.openedAt && row('Abierta', escapeHtml(formatDateTimeFull(report.openedAt))),
    report.closedAt && row('Cerrada', escapeHtml(formatDateTimeFull(report.closedAt))),
    report.closedByUsername && report.closedByUsername !== report.username && row('Cerró', escapeHtml(report.closedByUsername)),
  ].filter(Boolean).join('');

  const cashReceived = num(report.cashSales) + num(report.cashCreditPayments) - num(report.cashRefunds) + num(report.cashIn);
  const cash = [
    row('Ventas en efectivo', money(report.cashSales)),
    num(report.cashCreditPayments) > 0 && row('Abonos en efectivo', money(report.cashCreditPayments)),
    num(report.cashRefunds) > 0 && row('Devoluciones', `-${money(report.cashRefunds)}`),
    ...moneyIn.map((m) => row(`Entrada: ${m.reason}`, money(m.amount))),
    row('Total efectivo recibido', `<b>${money(cashReceived)}</b>`),
  ].filter(Boolean).join('');

  const lines = report.nonCashPayments || [];
  const otherTotal = lines.reduce((sum, l) => sum + num(l.amount), 0);
  const others = [
    ...lines.map((l) => row(`${paymentLabel(l.method)} (${l.count})`, money(l.amount))),
    lines.length === 0 ? note('Sin transferencias') : row('Total transferencias',`<b>${money(otherTotal)}</b>`),
    num(report.creditSales) > 0 && row('Vendido a fiado', money(report.creditSales)),
  ].filter(Boolean).join('');

  const expenses = [
    ...moneyOut.map((m) => row(m.reason, `-${money(m.amount)}`)),
    moneyOut.length === 0 ? note('Sin gastos') : row('Total gastos', `<b>-${money(report.cashOut)}</b>`),
  ].join('');

  const diff = num(report.difference);
  const count = report.countedCash == null ? '' : [
    row('Efectivo contado', money(report.countedCash)),
    row('Diferencia', diff === 0 ? 'Cuadra' : `${diff < 0 ? 'Faltante' : 'Sobrante'} ${money(Math.abs(diff))}`),
    report.note && `<tr><td colspan="2" class="s">Nota: ${escapeHtml(report.note)}</td></tr>`,
  ].filter(Boolean).join('');

  return `<!doctype html><html><head><meta charset="utf-8"><title>Cierre de caja #${escapeHtml(report.sessionId)}</title>
<style>${TICKET_CSS}</style></head>
<body>${storeHeaderHtml(store)}<hr><h2>Cierre de caja</h2><table>${info}</table><hr>
<table>${row('Base (efectivo inicial)', `<b>${money(report.openingFloat)}</b>`)}</table><hr>
<div class="sec">EFECTIVO RECIBIDO</div><table>${cash}</table><hr>
<div class="sec">TRANSFERENCIAS Y OTROS MEDIOS</div><table>${others}</table><hr>
<div class="sec">GASTOS</div><table>${expenses}</table><hr>
<div class="sec">EFECTIVO A ENTREGAR</div><div class="grand">${money(report.expectedCash)}</div>
<div class="c s">Base + efectivo recibido - gastos</div>
${count ? `<hr><table>${count}</table>` : ''}<hr>
<div class="c s">${escapeHtml(report.salesCount)} ventas en el turno</div>
<div class="c s">Impreso: ${escapeHtml(formatDateTimeFull(printedAt))}</div>
</body></html>`;
}

/** Imprime la tirilla de cierre ya armada. Devuelve false si no se pudo preparar la impresión. */
export function printCashClosing(report, store) {
  return printHtml(buildCashClosingHtml(report, store));
}

/**
 * Lee el reporte de cierre del turno y la identidad del local, y los imprime. Sin la identidad del local la tirilla
 * sale igual, sin encabezado. Devuelve false si no se pudo leer el reporte o preparar la impresión.
 */
export async function printSessionClosing(sessionId) {
  try {
    const [report, store] = await Promise.all([
      getCashClosingReportApi(sessionId),
      getBrandingApi().catch(() => null),
    ]);
    return printCashClosing(report, store);
  } catch {
    return false;
  }
}
