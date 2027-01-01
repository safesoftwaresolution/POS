import React from 'react';
import { Printer } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import { getDailySalesReportApi } from '../../services/reportsApi';
import { AreaChart } from '../dashboard/charts';
import { Button } from '../ui';
import { fillDailySeries } from '../../utils/business';
import { formatNumber, money, paymentLabel } from '../../utils/format';
import { printSalesSummary } from '../../utils/printSalesSummary';
import { shortDate } from '../../utils/trackedProducts';

/** Administrator only: consolidated sales of the selected dates, with each day and a printable receipt. */
export default function DailySummaryPanel({ dateFrom, dateTo, store }) {
  const { notify } = useModal();
  const { data, loading, error } = useLoad(
    () => getDailySalesReportApi(dateFrom, dateTo),
    [dateFrom, dateTo],
    { initial: null, autoRefresh: true, errorMessage: 'No se pudo cargar el consolidado.' },
  );

  const days = data?.days || [];
  const methods = Object.entries(data?.totalByPaymentMethod || {});
  const series = fillDailySeries(days.map((d) => ({ date: d.date, amount: d.netTotal })), dateFrom, dateTo);

  const print = () => {
    if (!printSalesSummary(data, store)) {
      notify('No se pudo preparar la impresión. Inténtalo de nuevo.', { title: 'Imprimir consolidado' });
    }
  };

  return (
    <div className="bento-card p-6 space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-3">
        <div>
          <span className="text-[11px] font-extrabold uppercase tracking-wider text-ink-muted">Total del período</span>
          <div data-testid="period-total" className="text-3xl font-black text-ink tabular-nums">
            {loading || !data ? '…' : money(data.netTotal)}
          </div>
          {!loading && data && (
            <p className="text-xs font-semibold text-ink-soft">
              {formatNumber(data.salesCount)} {Number(data.salesCount) === 1 ? 'venta' : 'ventas'}
              {Number(data.totalReturned) > 0 && ` · devoluciones -${money(data.totalReturned)}`}
              {methods.map(([method, amount]) => ` · ${paymentLabel(method)} ${money(amount)}`).join('')}
            </p>
          )}
        </div>
        <Button size="sm" variant="outline" icon={Printer} onClick={print} disabled={loading || !!error || days.length === 0}>
          Imprimir consolidado
        </Button>
      </div>

      {error && <p role="alert" className="text-xs font-bold text-red-500">{error}</p>}

      {!loading && series.length > 1 && days.length > 0 && <AreaChart data={series} formatValue={money} className="h-36" />}

      {!loading && days.length > 0 && (
        <div className="max-h-64 overflow-y-auto">
          <table className="w-full text-xs">
            <thead>
              <tr className="text-left text-[10px] font-extrabold uppercase tracking-wider text-ink-muted border-b border-line">
                <th className="py-2">Día</th>
                <th className="py-2 text-right">Ventas</th>
                <th className="py-2 text-right">Total</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {days.map((d) => (
                <tr key={d.date}>
                  <td className="py-2 font-semibold text-ink">{shortDate(d.date)}</td>
                  <td className="py-2 text-right tabular-nums text-ink-soft">{formatNumber(d.salesCount)}</td>
                  <td className="py-2 text-right tabular-nums font-black text-ink">{money(d.netTotal)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
