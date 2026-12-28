import React, { useState } from 'react';
import { Printer, TrendingUp } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import { getTrackedProductsRevenueApi } from '../../services/reportsApi';
import { getBrandingApi } from '../../services/settingsApi';
import { Button, DateRangeFilter, EmptyState } from '../ui';
import { dayEnd, dayStart, isoDaysAgo, money } from '../../utils/format';
import { printProductReceipt, printTrackedProducts } from '../../utils/printTrackedProducts';
import { quantityLabel, summarizeTracked } from '../../utils/trackedProducts';

/**
 * Administrator only: how much each product marked in Productos generated in a date range (net of returns), with
 * quick ranges (Hoy, 7 días, Este mes) and a printable receipt.
 */
export default function TrackedProductsPanel() {
  const [dateFrom, setDateFrom] = useState(isoDaysAgo(6));
  const [dateTo, setDateTo] = useState(isoDaysAgo(0));
  const { notify } = useModal();

  const { data, loading, error } = useLoad(
    () => getTrackedProductsRevenueApi(dayStart(dateFrom), dayEnd(dateTo)),
    [dateFrom, dateTo],
    { initial: [], errorMessage: 'No se pudo cargar el total por producto.' },
  );
  // Loaded with the panel, like the sale ticket: the receipt is printed right on the click.
  const { data: store } = useLoad(getBrandingApi, [], { initial: null });

  const rows = data || [];
  const summary = summarizeTracked(rows);

  const range = { from: dateFrom, to: dateTo };
  const warnIfFailed = (printed) => {
    if (!printed) notify('No se pudo preparar la impresión. Inténtalo de nuevo.', { title: 'Imprimir tirilla' });
  };
  const print = () => warnIfFailed(printTrackedProducts(rows, range, store));
  // The row as the server sent it: the receipt of one product does not use the share of the total.
  const printOne = (productId) => warnIfFailed(printProductReceipt(rows.find((r) => r.productId === productId), range, store));

  return (
    <div className="space-y-4">
      <div className="bento-card p-4 flex flex-col lg:flex-row gap-3 lg:items-start lg:justify-between">
        <DateRangeFilter from={dateFrom} to={dateTo} onChange={(from, to) => { setDateFrom(from); setDateTo(to); }} />
        <Button size="sm" variant="outline" icon={Printer} onClick={print} disabled={loading || rows.length === 0}>
          Imprimir tirilla
        </Button>
      </div>

      {error && <div className="p-3.5 rounded-2xl border border-red-200 bg-red-50 dark:bg-red-500/10 text-xs font-bold text-red-600">{error}</div>}

      <div className="bento-card p-6">
        {loading ? (
          <div className="py-12 text-center text-xs font-bold text-ink-muted">Calculando totales...</div>
        ) : rows.length === 0 ? (
          <EmptyState
            icon={TrendingUp}
            title="Aún no sigues ningún producto"
            description="En Productos, pulsa el ícono de tendencia de los productos que quieras ver aquí"
          />
        ) : (
          <>
            <table className="table-cards w-full text-left text-xs">
              <thead>
                <tr className="border-b border-line text-ink-muted uppercase tracking-wider font-extrabold text-[10px]">
                  <th className="py-3 px-3">Producto</th>
                  <th className="py-3 px-3 text-right">Cantidad</th>
                  <th className="py-3 px-3 text-right">Ventas</th>
                  <th className="py-3 px-3 text-right">Vendido</th>
                  <th className="py-3 px-3 text-right">Devoluciones</th>
                  <th className="py-3 px-3 text-right">Generado</th>
                  <th className="py-3 px-3 text-right">% del total</th>
                  <th className="py-3 px-3 text-right"></th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {summary.rows.map((r) => (
                  <tr key={r.productId}>
                    <td data-label="" className="py-3 px-3 font-bold text-sm text-ink">{r.productName}</td>
                    <td data-label="Cantidad" className="py-3 px-3 text-right tabular-nums text-ink-soft">{quantityLabel(r)}</td>
                    <td data-label="Ventas" className="py-3 px-3 text-right tabular-nums text-ink-soft">{r.salesCount}</td>
                    <td data-label="Vendido" className="py-3 px-3 text-right tabular-nums text-ink-soft">{money(r.grossAmount)}</td>
                    <td data-label="Devoluciones" className="py-3 px-3 text-right tabular-nums text-ink-soft">
                      {Number(r.returnedAmount) > 0 ? `-${money(r.returnedAmount)}` : '—'}
                    </td>
                    <td data-label="Generado" className="py-3 px-3 text-right tabular-nums font-black text-sm text-ink">{money(r.netAmount)}</td>
                    <td data-label="% del total" className="py-3 px-3 text-right tabular-nums text-ink-soft">{r.share}%</td>
                    <td data-label="" className="py-3 px-3 text-right">
                      <button
                        type="button"
                        onClick={() => printOne(r.productId)}
                        title="Imprimir tirilla de este producto"
                        aria-label={`Imprimir tirilla de ${r.productName}`}
                        className="p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 hover:text-brand cursor-pointer"
                      >
                        <Printer className="w-4 h-4" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="mt-4 pt-4 border-t border-line flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2 text-xs font-bold text-ink-soft">
              <span>No incluye lo vendido dentro de combos.</span>
              <span data-testid="tracked-total">
                Total generado: <span className="text-brand text-base tabular-nums">{money(summary.totalNet)}</span>
              </span>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
