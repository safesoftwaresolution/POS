import { formatNumber } from './format';

const num = (value) => Number(value) || 0;

/** Cantidad vendida de un producto seguido: unidades, o kilos si se vende por peso (llega en gramos). */
export function quantityLabel(row) {
  if (row.soldByWeight) {
    return `${(num(row.quantitySold) / 1000).toLocaleString('es-CO', { maximumFractionDigits: 3 })} kg`;
  }
  return `${formatNumber(row.quantitySold)} und`;
}

/** "2026-10-01" → "01/10/2026" (sin pasar por Date: un ISO sin hora se leería en UTC y podría cambiar de día). */
export function shortDate(isoDate) {
  const [year, month, day] = String(isoDate || '').split('-');
  return year && month && day ? `${day}/${month}/${year}` : '—';
}

/**
 * Totales del reporte de productos seguidos (`TrackedProductRevenueDto[]`): vendido, devuelto y generado, y por
 * producto su parte del total generado (%, entero) y el promedio por venta. `best` es el que más generó, o null si
 * ninguno vendió.
 */
export function summarizeTracked(rows) {
  const list = rows || [];
  const totalNet = list.reduce((sum, r) => sum + num(r.netAmount), 0);
  const totalGross = list.reduce((sum, r) => sum + num(r.grossAmount), 0);
  const totalReturned = list.reduce((sum, r) => sum + num(r.returnedAmount), 0);
  const withShare = list.map((r) => ({
    ...r,
    share: totalNet > 0 ? Math.round((num(r.netAmount) / totalNet) * 100) : 0,
    averagePerSale: num(r.salesCount) > 0 ? Math.round(num(r.netAmount) / num(r.salesCount)) : 0,
  }));
  const best = withShare.reduce((top, r) => (num(r.netAmount) > num(top?.netAmount) ? r : top), null);
  return { rows: withShare, totalNet, totalGross, totalReturned, best };
}
