import React from 'react';
import { X } from 'lucide-react';
import { heldTicketLabel } from '../../utils/heldTickets';

/** Borradores pendientes de cobro: tocar uno lo trae al ticket, la X lo descarta. */
export default function HeldTickets({ tickets, onResume, onDiscard }) {
  if (tickets.length === 0) return null;
  return (
    <div className="shrink-0 flex flex-wrap items-center gap-1.5 px-4 py-2 border-b border-line">
      <span className="text-[11px] font-bold text-ink-soft">Guardadas:</span>
      {tickets.map((ticket) => (
        <span key={ticket.id} className="flex items-center rounded-lg bg-brand/10 text-brand">
          <button type="button" onClick={() => onResume(ticket.id)} className="text-[11px] font-extrabold pl-2 pr-1 py-1 cursor-pointer">
            {heldTicketLabel(ticket)} · {ticket.lines.length} {ticket.lines.length === 1 ? 'ítem' : 'ítems'}
          </button>
          <button
            type="button"
            onClick={() => onDiscard(ticket.id)}
            aria-label={`Descartar ${heldTicketLabel(ticket)}`}
            className="p-1 pr-1.5 hover:text-red-600 cursor-pointer"
          >
            <X className="w-3 h-3" />
          </button>
        </span>
      ))}
    </div>
  );
}
