import React, { useState } from 'react';

/** Quantity of a ticket line, typed. It applies on Enter or on leaving the field. */
export default function QuantityInput({ value, label, onCommit }) {
  const [draft, setDraft] = useState(null);

  const commit = () => {
    const typed = parseInt(draft, 10);
    setDraft(null);
    if (typed > 0 && typed !== value) onCommit(typed);
  };

  return (
    <input
      inputMode="numeric"
      aria-label={`Cantidad de ${label}`}
      value={draft ?? value}
      onFocus={(e) => e.target.select()}
      onChange={(e) => setDraft(e.target.value.replace(/\D/g, ''))}
      onBlur={commit}
      onKeyDown={(e) => { if (e.key === 'Enter') e.currentTarget.blur(); }}
      className="w-10 bg-transparent text-center text-xs font-black text-ink tabular-nums focus:outline-none focus:ring-1 focus:ring-brand rounded"
    />
  );
}
