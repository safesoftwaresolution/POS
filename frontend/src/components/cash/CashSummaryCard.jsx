import React from 'react';
import { Landmark } from 'lucide-react';
import { LoadingRows, RankedList, SectionCard } from '../analytics/parts';
import sortedEntries from '../analytics/sortedEntries';
import useLoad from '../../hooks/useLoad';
import { getCashSummaryApi } from '../../services/cashRegisterApi';
import { money, paymentLabel } from '../../utils/format';

/** Resumen de los turnos del período (administrador y supervisor). Lo que hay ahora en cada caja va aparte. */
export default function CashSummaryCard({ dateFrom, dateTo, refreshKey = 0 }) {
  const { data, loading, error } = useLoad(
    () => getCashSummaryApi(dateFrom, dateTo),
    [dateFrom, dateTo, refreshKey],
    { initial: null, autoRefresh: true, errorMessage: 'No se pudo cargar el consolidado.' },
  );
  const byMethod = sortedEntries(data?.totalByPaymentMethod, paymentLabel);

  return (
    <SectionCard icon={Landmark} title="Resumen del período" subtitle="Lo contado al cerrar y lo vendido en los turnos de estas fechas">
      {error && <p role="alert" className="text-xs font-bold text-red-500">{error}</p>}
      {loading && !data ? <LoadingRows /> : data && (
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <Stat label="Efectivo contado en cierres" value={money(data.countedCash)} />
            <Stat label={Number(data.netDifference) < 0 ? 'Faltante' : 'Sobrante'} value={money(Math.abs(Number(data.netDifference)))} />
          </div>
          <RankedList entries={byMethod} emptyLabel="Sin ventas en los turnos de este período" />
        </div>
      )}
    </SectionCard>
  );
}

function Stat({ label, value }) {
  return (
    <div>
      <span className="text-[11px] font-extrabold uppercase text-ink-muted">{label}</span>
      <div className="text-xl font-black text-ink tabular-nums mt-0.5">{value}</div>
    </div>
  );
}
