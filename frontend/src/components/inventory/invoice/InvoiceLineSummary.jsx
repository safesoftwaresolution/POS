import React from 'react';
import { Badge, Button } from '../../ui';
import { moneyExact } from '../../../utils/format';

/** Una línea ya lista, en una sola fila: lo suficiente para compararla con la factura. */
export default function InvoiceLineSummary({ index, row, product, cost, onOpen }) {
  const name = row.mode === 'new' ? row.newProduct.name : product?.name;
  const units = Number(row.quantity) * Number(row.unitsPerPackage);

  return (
    <div className="flex items-center gap-3 border border-line rounded-2xl px-4 py-2.5 bg-card">
      <div className="min-w-0 flex-1">
        <p className="text-xs font-extrabold text-ink truncate">{index + 1}. {row.description}</p>
        <p className="text-[11px] font-semibold text-ink-soft truncate">
          {row.excluded
            ? 'No entra al inventario'
            : `${name} · ${units} ${units === 1 ? 'unidad' : 'unidades'}${cost === null ? '' : ` · costo ${moneyExact(cost)} c/u`}`}
        </p>
      </div>
      {row.excluded
        ? <Badge>Excluida</Badge>
        : <Badge tone="success">{row.mode === 'new' ? 'Lista · nuevo' : 'Lista'}</Badge>}
      <Button variant="ghost" size="sm" aria-label={`Editar línea ${index + 1}`} onClick={onOpen}>Editar</Button>
    </div>
  );
}
