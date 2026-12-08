import React, { useState } from 'react';
import InvoiceHeaderFields from './InvoiceHeaderFields';
import InvoiceLineCard from './InvoiceLineCard';
import InvoiceLineSummary from './InvoiceLineSummary';
import { Select } from '../../ui';
import { applyCategory, lineIssue, pendingReason, uncategorizedNewRows } from '../../../utils/invoiceSteps';

/** Paso de las líneas: las dudosas se ven abiertas y las listas quedan en una fila. */
export default function InvoiceItemsStep({
  draft, header, rows, categories, costs, adjustsAmounts, productFor, salePriceFor, onRowsChange, headerFields,
}) {
  const [onlyPending, setOnlyPending] = useState(false);
  const isShown = (row) => productFor(row) !== null;
  const alertsFor = (index) => draft.alerts.filter((a) => a.line === index);
  const reasons = rows.map((row, index) => pendingReason(header, row, alertsFor(index), isShown));
  const pending = reasons.filter(Boolean).length;
  const uncategorized = uncategorizedNewRows(rows);
  const setRow = (index, next) => onRowsChange((current) => current.map((r, i) => (i === index ? next : r)));
  // Una línea que se está editando no desaparece del filtro al quedar completa.
  const visible = (row, index) => !onlyPending || reasons[index] !== null || row.open === true;

  return (
    <div className="space-y-4">
      <InvoiceHeaderFields draft={draft} header={header} {...headerFields} />

      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-line pt-3">
        <div>
          <p aria-live="polite" className="text-xs font-extrabold text-ink">
            {rows.length - pending} de {rows.length} líneas listas
          </p>
          <p className="text-[11px] font-semibold text-ink-soft">
            {pending === 0 ? 'No queda nada por revisar.' : `${pending} por revisar.`}
          </p>
        </div>
        <label className="flex items-center gap-1.5 text-[11px] font-bold text-ink-soft cursor-pointer">
          <input type="checkbox" checked={onlyPending} onChange={(e) => setOnlyPending(e.target.checked)} />
          Ver solo las pendientes
        </label>
      </div>

      {uncategorized > 1 && (
        <Select
          label={`Categoría para los ${uncategorized} productos nuevos sin categoría`}
          value=""
          onChange={(e) => {
            const categoryId = e.target.value;
            if (categoryId) onRowsChange((current) => applyCategory(current, categoryId));
          }}
        >
          <option value="">Elige una categoría para todos</option>
          {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
        </Select>
      )}

      {rows.map((row, index) => {
        if (!visible(row, index)) return null;
        const cost = costs?.[index] ?? null;
        // Las filas no se reordenan ni se eliminan: el índice es estable.
        if (!(row.open ?? reasons[index] !== null)) {
          return (
            <InvoiceLineSummary
              key={index}
              index={index}
              row={row}
              product={productFor(row)}
              cost={cost}
              onOpen={() => setRow(index, { ...row, open: true })}
            />
          );
        }
        return (
          <InvoiceLineCard
            key={index}
            index={index}
            row={row}
            product={productFor(row)}
            categories={categories}
            alerts={alertsFor(index)}
            reason={reasons[index]}
            canClose={row.excluded || lineIssue(header, row, isShown) === null}
            adjustsAmounts={adjustsAmounts}
            cost={cost}
            salePrice={salePriceFor(row)}
            // Se queda abierta mientras la persona la edita.
            onChange={(next) => setRow(index, { ...next, open: true })}
            onClose={() => setRow(index, { ...row, reviewed: true, open: false })}
          />
        );
      })}
    </div>
  );
}
