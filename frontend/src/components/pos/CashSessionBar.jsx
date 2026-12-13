import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Wallet } from 'lucide-react';
import { Button } from '../ui';
import { cx } from '../ui/cx';
import OpenCashModal from '../cash/OpenCashModal';
import CashMovementModal from '../cash/CashMovementModal';
import CloseCashModal from '../cash/CloseCashModal';
import ForgottenCashModal from './ForgottenCashModal';
import useCashSession from '../../hooks/useCashSession';
import { isForgottenSession } from '../../utils/cashSession';
import { formatDateTime, money } from '../../utils/format';

/**
 * Franja del POS con el estado de la caja del usuario: sin caja abierta ofrece abrirla; con ella, lleva a cerrarla.
 * Si quedó abierta de un día anterior, lo recuerda con un diálogo y la franja queda en alerta hasta que se cierre.
 */
export default function CashSessionBar() {
  const { session, loading, reload } = useCashSession();
  const [opening, setOpening] = useState(false);
  const [moving, setMoving] = useState(false);
  const [closing, setClosing] = useState(null);
  const [remindedId, setRemindedId] = useState(null);
  if (loading && !session) return null;

  const forgotten = isForgottenSession(session);
  // Se guarda la caja que se iba a cerrar: el refresco automático no debe cambiar la que se está contando.
  const startClosing = () => { setRemindedId(session.id); setClosing(session); };
  const closed = () => { setClosing(null); setOpening(true); reload(); };

  return (
    <div className={cx('flex items-center justify-between gap-3 px-4 py-2 border-b text-xs font-bold',
      forgotten ? 'border-amber-200 bg-amber-50 dark:border-amber-500/20 dark:bg-amber-500/20' : 'border-line bg-card')}
    >
      <span className={cx('flex items-center gap-2', forgotten ? 'text-amber-700 dark:text-amber-400' : 'text-ink-soft')}>
        <Wallet className={cx('w-4 h-4', !forgotten && 'text-brand')} />
        {forgotten && <>Caja sin cerrar desde {formatDateTime(session.openedAt)}</>}
        {!forgotten && (session ? <>Caja abierta · esperado {money(session.expectedCash)}</> : 'Sin caja abierta')}
      </span>
      {session
        ? (
          <span className="flex items-center gap-3">
            <button type="button" onClick={() => setMoving(true)} className="text-ink-soft hover:text-ink cursor-pointer">Entrada / salida</button>
            {forgotten
              ? <Button size="sm" onClick={startClosing}>Cerrar caja</Button>
              : <Link to="/cash" className="text-brand hover:underline">Cerrar caja</Link>}
          </span>
        )
        : <Button size="sm" onClick={() => setOpening(true)}>Abrir caja</Button>}
      {moving && <CashMovementModal onClose={() => setMoving(false)} onSaved={() => { setMoving(false); reload(); }} />}
      {forgotten && remindedId !== session.id && (
        <ForgottenCashModal session={session} onCloseCash={startClosing} onDismiss={() => setRemindedId(session.id)} />
      )}
      {closing && <CloseCashModal session={closing} onClose={() => setClosing(null)} onClosed={closed} />}
      {opening && <OpenCashModal onClose={() => setOpening(false)} onOpened={() => { setOpening(false); reload(); }} />}
    </div>
  );
}
