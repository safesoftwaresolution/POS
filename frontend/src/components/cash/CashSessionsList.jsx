import React, { useState } from 'react';
import { History, Printer } from 'lucide-react';
import { Badge, Button } from '../ui';
import Pager from '../ui/Pager';
import { LoadingRows, SectionCard } from '../analytics/parts';
import CloseCashModal from './CloseCashModal';
import CashMovements from './CashMovements';
import useLoad from '../../hooks/useLoad';
import usePermissions from '../../hooks/usePermissions';
import { listCashSessionsApi } from '../../services/cashRegisterApi';
import { describeDifference } from '../../utils/cashSession';
import { printSessionClosing } from '../../utils/printCashClosing';
import { formatDateTime, money } from '../../utils/format';

/** Turnos de caja del período (un vendedor ve solo los suyos). El administrador cierra los que quedaron abiertos. */
export default function CashSessionsList({ dateFrom, dateTo, refreshKey = 0, onChanged }) {
  const { isAdmin } = usePermissions();
  const [page, setPage] = useState(0);
  const [forcing, setForcing] = useState(null);
  const [printing, setPrinting] = useState(null);
  const [printError, setPrintError] = useState('');

  const reprint = async (sessionId) => {
    setPrinting(sessionId);
    setPrintError('');
    if (!(await printSessionClosing(sessionId))) setPrintError('No se pudo imprimir la tirilla de cierre.');
    setPrinting(null);
  };

  const { data, loading, error, reload } = useLoad(
    () => listCashSessionsApi({ dateFrom, dateTo, page, size: 10 }),
    [dateFrom, dateTo, page, refreshKey],
    { initial: null, autoRefresh: true, errorMessage: 'No se pudieron cargar los turnos de caja.' },
  );
  const sessions = data?.content || [];

  return (
    <SectionCard icon={History} title="Turnos de caja" subtitle="Quién abrió, cuánto se esperaba y cómo cerró">
      {error && <p role="alert" className="text-xs font-bold text-red-500">{error}</p>}
      {printError && <p role="alert" className="text-xs font-bold text-red-500">{printError}</p>}
      {loading && !data ? <LoadingRows /> : sessions.length === 0 ? (
        <p className="text-xs font-semibold text-ink-muted">Sin turnos de caja en este período</p>
      ) : (
        <div className="space-y-2">
          {sessions.map((s) => {
            const diff = describeDifference(s.difference, money);
            return (
              <div key={s.id} className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-2xl border border-line">
                <div className="min-w-0">
                  <p className="text-xs font-extrabold text-ink">{s.username} · {formatDateTime(s.openedAt)}</p>
                  <p className="text-[11px] text-ink-soft font-medium">
                    Esperado {money(s.expectedCash)}{s.countedCash != null && ` · contado ${money(s.countedCash)}`}{` · ${s.salesCount} ventas`}
                  </p>
                  {s.note && <p className="text-[11px] text-ink-muted italic">“{s.note}”</p>}
                  <CashMovements session={s} />
                </div>
                <div className="flex items-center gap-2">
                  {s.status === 'OPEN' ? <Badge tone={s.stale ? 'warning' : 'info'}>{s.stale ? 'Abierta de más' : 'Abierta'}</Badge>
                    : diff && <Badge tone={diff.tone}>{Number(s.difference) === 0 ? 'Cuadra' : money(s.difference)}</Badge>}
                  {isAdmin && s.status === 'OPEN' && <Button size="sm" variant="outline" onClick={() => setForcing(s)}>Cerrar</Button>}
                  {s.status === 'CLOSED' && (
                    <Button size="sm" variant="soft" icon={Printer} loading={printing === s.id} onClick={() => reprint(s.id)}>
                      Imprimir cierre
                    </Button>
                  )}
                </div>
              </div>
            );
          })}
          <Pager page={page} totalPages={data?.totalPages} totalElements={data?.totalElements} onChange={setPage} />
        </div>
      )}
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
