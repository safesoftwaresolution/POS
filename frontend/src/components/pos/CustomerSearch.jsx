import React from 'react';

/** Narrows the customer list next to it: the point of sale only holds one page of customers. */
export default function CustomerSearch({ value, onChange }) {
  return (
    <input
      type="search"
      aria-label="Buscar cliente"
      placeholder="Buscar cliente por nombre o documento"
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className="w-full bg-card border border-line rounded-xl p-2 text-xs font-bold text-ink focus:outline-none focus:border-ink"
    />
  );
}
