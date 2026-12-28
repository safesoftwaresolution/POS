import React, { useState } from 'react';
import { Banknote } from 'lucide-react';
import { Badge, Button } from '../ui';
import { LoadingRows, SectionCard } from '../analytics/parts';
import CloseCashModal from './CloseCashModal';
import CashMovements from './CashMovements';
import useLoad from '../../hooks/useLoad';
import usePermissions from '../../hooks/usePermissions';
import { listCashSessionsApi } from '../../services/cashRegisterApi';
import { formatDateTime, money, paymentLabel } from '../../utils/format';

/**
 * Lo que hay ahora mismo en cada caja abierta, por cajero. Sin filtro de fechas: un turno abierto ayer sigue teniendo
 * plata hoy.
 */
export default function OpenDrawers({ refreshKey = 0, onChanged }) {
  const { isAdmin } = usePermissions();
  const [forcing, setForcing] = useState(null);
  const { data, loading, error, reload } = useLoad(
    () => listCashSessionsApi({ status: 'OPEN', size: 100 }),
    [refreshKey],
    { initial: null, autoRefresh: true, errorMessage: 'No se pudieron cargar las cajas abiertas.' },
  );
  const drawers = data?.content || [];
  const total = drawers.reduce((sum, s) => sum + Number(s.expectedCash || 0), 0);

  return (
    <SectionCard icon={Banknote} title="Efectivo en caja ahora" subtitle="Cuánto debe tener cada cajero en este momento">
      {error && <p role="alert" className="text-xs font-bold text-red-500">{error}</p>}
      {loading && !data ? <LoadingRows /> : data && (drawers.length === 0 ? (
        <p className="text-xs font-semibold text-ink-muted">Nadie tiene la caja abierta en este momento.</p>
      ) : (
        <div className="space-y-4">
          <div>
            <div className="text-3xl font-black text-ink tabular-nums">{money(total)}</div>
            <p className="text-[11px] font-semibold text-ink-muted">
              {drawers.length === 1 ? 'en 1 caja abierta' : `en ${drawers.length} cajas abiertas`}
            </p>
          </div>
          <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            {drawers.map((s) => (
              <article key={s.id} aria-label={`Caja de ${s.username}`} className="p-4 rounded-2xl border border-line space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <h4 className="text-sm font-extrabold text-ink truncate">{s.username}</h4>
                  <Badge tone={s.stale ? 'warning' : 'info'}>{s.stale ? 'Abierta de más' : 'Abierta'}</Badge>
                </div>
                <div className="text-2xl font-black text-ink tabular-nums">{money(s.expectedCash)}</div>
                <p className="text-[11px] text-ink-soft font-medium">
                  Abrió {formatDateTime(s.openedAt)} con {money(s.openingFloat)} · {s.salesCount} ventas
                </p>
                {Object.entries(s.totalByPaymentMethod || {}).map(([method, amount]) => (
                  <div key={method} className="flex justify-between text-xs font-bold text-ink">
                    <span>{paymentLabel(method)}</span><span className="tabular-nums">{money(amount)}</span>
                  </div>
                ))}
                <CashMovements session={s} />
                {isAdmin && <Button size="sm" variant="outline" onClick={() => setForcing(s)}>Cerrar esta caja</Button>}
              </article>
            ))}
          </div>
        </div>
      ))}
      {forcing && (
        <CloseCashModal
          session={forcing}
          force
          onClose={() => setForcing(null)}
          onClosed={() => { setForcing(null); reload(); onChanged?.(); }}
        />
      )}
    </SectionCard>
  );
}
