import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import { getCashMovementsApi } from '../../services/cashRegisterApi';
import { formatDateTime, money } from '../../utils/format';

function List({ session }) {
  const { data, error } = useLoad(
    () => getCashMovementsApi(session.id),
    [session.id, session.cashIn, session.cashOut],
    { initial: [], errorMessage: 'No se pudieron cargar los movimientos.' },
  );
  if (error) return <p role="alert" className="text-[11px] font-semibold text-red-500">{error}</p>;
  return (
    <ul className="mt-1 space-y-1">
      {data.map((m) => (
        <li key={m.id} className="flex justify-between gap-3 text-[11px] text-ink-soft font-medium">
          <span className="min-w-0 truncate">{formatDateTime(m.createdAt)} · {m.reason}</span>
          <span className="tabular-nums font-bold text-ink">{m.type === 'OUT' ? '−' : '+'}{money(m.amount)}</span>
        </li>
      ))}
    </ul>
  );
}

/** Entradas y salidas de un turno: el resumen siempre, el detalle al pedirlo. Nada si no hubo. */
export default function CashMovements({ session }) {
  const [open, setOpen] = useState(false);
  const cashIn = Number(session.cashIn || 0);
  const cashOut = Number(session.cashOut || 0);
  if (!cashIn && !cashOut) return null;

  return (
    <div className="w-full">
      <button type="button" aria-expanded={open} onClick={() => setOpen((v) => !v)} className="text-[11px] font-bold text-brand hover:underline cursor-pointer">
        Entradas {money(cashIn)} · Salidas {money(cashOut)}
      </button>
      {open && <List session={session} />}
    </div>
  );
}
