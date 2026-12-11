import React, { useState } from 'react';
import { Wallet } from 'lucide-react';
import { Badge, Button } from '../ui';
import OpenCashModal from './OpenCashModal';
import CloseCashModal from './CloseCashModal';
import CashMovementModal from './CashMovementModal';
import CashMovements from './CashMovements';
import { formatDateTime, money, paymentLabel } from '../../utils/format';

/** "Mi caja": abrir, ver lo que va y cerrar la caja del usuario actual. */
export default function MyCashCard({ session, loading, onChanged }) {
  const [modal, setModal] = useState(null);

  const done = () => { setModal(null); onChanged?.(); };
  const byMethod = Object.entries(session?.totalByPaymentMethod || {});

  return (
    <div className="bento-card p-6">
      <div className="flex items-center justify-between gap-3 mb-4">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-full bg-brand/10 flex items-center justify-center text-brand shrink-0">
            <Wallet className="w-5 h-5" />
          </div>
          <div>
            <h3 className="text-sm font-extrabold text-ink">Mi caja</h3>
            <p className="text-[11px] text-ink-soft font-medium">
              {session ? `Abierta desde ${formatDateTime(session.openedAt)} con ${money(session.openingFloat)}` : 'No tienes una caja abierta'}
            </p>
          </div>
        </div>
        {session ? (
          <div className="flex flex-wrap justify-end gap-2">
            <Button variant="soft" onClick={() => setModal('movement')}>Entrada / salida</Button>
            <Button variant="outline" onClick={() => setModal('close')}>Cerrar caja</Button>
          </div>
        ) : <Button onClick={() => setModal('open')} disabled={loading}>Abrir caja</Button>}
      </div>

      {session && (
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div>
            <span className="text-[11px] font-extrabold uppercase text-ink-muted">Efectivo esperado</span>
            <div className="text-2xl font-black text-ink tabular-nums mt-0.5">{money(session.expectedCash)}</div>
          </div>
          <div>
            <span className="text-[11px] font-extrabold uppercase text-ink-muted">Ventas</span>
            <div className="text-2xl font-black text-ink tabular-nums mt-0.5">{session.salesCount}</div>
          </div>
          <div className="space-y-1">
            <span className="text-[11px] font-extrabold uppercase text-ink-muted">Vendido por método</span>
            {byMethod.length === 0 && <p className="text-xs font-semibold text-ink-muted">Aún sin ventas</p>}
            {byMethod.map(([method, amount]) => (
              <div key={method} className="flex justify-between text-xs font-bold text-ink">
                <span>{paymentLabel(method)}</span><span className="tabular-nums">{money(amount)}</span>
              </div>
            ))}
          </div>
        </div>
      )}
      {session && <div className="mt-3"><CashMovements session={session} /></div>}
      {session?.stale && <div className="mt-4"><Badge tone="warning">Lleva abierta demasiado tiempo: ciérrala y abre una nueva</Badge></div>}

      {modal === 'movement' && <CashMovementModal onClose={() => setModal(null)} onSaved={done} />}
      {modal === 'open' && <OpenCashModal onClose={() => setModal(null)} onOpened={done} />}
      {modal === 'close' && <CloseCashModal session={session} onClose={() => setModal(null)} onClosed={done} />}
    </div>
  );
}
