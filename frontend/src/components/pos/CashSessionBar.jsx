import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Wallet } from 'lucide-react';
import { Button } from '../ui';
import OpenCashModal from '../cash/OpenCashModal';
import CashMovementModal from '../cash/CashMovementModal';
import useCashSession from '../../hooks/useCashSession';
import { money } from '../../utils/format';

/** Franja del POS con el estado de la caja del usuario: sin caja abierta ofrece abrirla; con ella, lleva a cerrarla. */
export default function CashSessionBar() {
  const { session, loading, reload } = useCashSession();
  const [opening, setOpening] = useState(false);
  const [moving, setMoving] = useState(false);
  if (loading && !session) return null;

  return (
    <div className="flex items-center justify-between gap-3 px-4 py-2 border-b border-line bg-card text-xs font-bold">
      <span className="flex items-center gap-2 text-ink-soft">
        <Wallet className="w-4 h-4 text-brand" />
        {session ? <>Caja abierta · esperado {money(session.expectedCash)}</> : 'Sin caja abierta'}
      </span>
      {session
        ? (
          <span className="flex items-center gap-3">
            <button type="button" onClick={() => setMoving(true)} className="text-ink-soft hover:text-ink cursor-pointer">Entrada / salida</button>
            <Link to="/cash" className="text-brand hover:underline">Cerrar caja</Link>
          </span>
        )
        : <Button size="sm" onClick={() => setOpening(true)}>Abrir caja</Button>}
      {moving && <CashMovementModal onClose={() => setMoving(false)} onSaved={() => { setMoving(false); reload(); }} />}
      {opening && <OpenCashModal onClose={() => setOpening(false)} onOpened={() => { setOpening(false); reload(); }} />}
    </div>
  );
}
