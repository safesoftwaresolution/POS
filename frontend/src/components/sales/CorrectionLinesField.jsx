import React, { useState } from 'react';
import { Trash2 } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import { Field, inputClass } from '../ui';
import { getPosCatalogApi } from '../../services/productsApi';
import asList from '../../utils/asList';
import { money } from '../../utils/format';
import { addLine, catalogEntries, lineKey, linesTotal } from '../../utils/correctionLines';

/** Every line the sale should end up with: change quantities, remove lines or add what was really sold. */
export default function CorrectionLinesField({ lines, onChange }) {
  const [search, setSearch] = useState('');
  const { data: products } = useLoad(() => asList(getPosCatalogApi()), [], { initial: [] });

  const term = search.trim().toLowerCase();
  const matches = term
    ? catalogEntries(products).filter((e) => e.name.toLowerCase().includes(term)).slice(0, 8)
    : [];

  return (
    <div className="space-y-3">
      <ul className="divide-y divide-line">
        {lines.map((line) => (
          <li key={lineKey(line)} className="flex items-center gap-2 py-2">
            <span className="flex-1 text-xs font-semibold text-ink">
              {line.name}
              <span className="block text-ink-muted">{money(line.unitPrice)}{line.soldByWeight ? ' / kg' : ''}</span>
            </span>
            <div className="w-24 shrink-0">
              <input type="number" min="1" step="1" value={line.quantity}
                aria-label={`${line.soldByWeight ? 'Gramos' : 'Cantidad'} de ${line.name}`}
                onChange={(e) => onChange(lines.map((l) => (l === line ? { ...l, quantity: e.target.value } : l)))}
                className={`${inputClass} text-right`} />
            </div>
            {line.soldByWeight && <span className="text-xs text-ink-muted">g</span>}
            <button type="button" aria-label={`Quitar ${line.name}`} onClick={() => onChange(lines.filter((l) => l !== line))}
              className="p-1.5 text-ink-muted hover:text-red-600 cursor-pointer">
              <Trash2 className="w-4 h-4" />
            </button>
          </li>
        ))}
      </ul>

      <Field label="Agregar producto">
        <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Buscar por nombre"
          className={inputClass} />
      </Field>
      {matches.length > 0 && (
        <ul className="rounded-2xl border border-line divide-y divide-line">
          {matches.map((e) => (
            <li key={lineKey(e)}>
              <button type="button" onClick={() => { onChange(addLine(lines, e)); setSearch(''); }}
                className="flex w-full justify-between gap-3 px-3 py-2 text-left text-xs font-semibold text-ink cursor-pointer">
                <span>{e.name}</span><span className="tabular-nums">{money(e.unitPrice)}</span>
              </button>
            </li>
          ))}
        </ul>
      )}

      <p className="flex justify-between text-sm font-black text-ink">
        <span>Suma de productos</span><span className="tabular-nums">{money(linesTotal(lines))}</span>
      </p>
      <p className="text-xs font-semibold text-ink-soft">
        El total final lo calcula el sistema al aprobar y conserva el descuento de la venta, si tenía.
      </p>
    </div>
  );
}
