import React from 'react';
import { Badge, inputClass } from '../../ui';
import { cx } from '../../ui/cx';
import { moneyExact } from '../../../utils/format';
import { gainOf } from '../../../utils/invoiceImport';

/**
 * El precio de venta de una línea, que siempre escribe la persona. En un producto existente el campo vacío
 * conserva el precio actual.
 */
export default function InvoicePriceRow({ index, row, product, cost, salePrice, onPrice }) {
  const isNew = row.mode === 'new';
  const name = isNew ? row.newProduct.name : product?.name ?? row.description;
  const gain = gainOf(salePrice, cost);
  const loses = gain !== null && gain.value < 0;
  // Un precio escrito vale para todas las líneas del producto: la que sigue vacía no conserva el actual.
  const fromAnotherLine = !isNew && row.newSalePrice === '' && product !== null && salePrice !== product.salePrice;
  let note = '';
  if (!isNew) {
    note = fromAnotherLine
      ? `Se aplicará ${moneyExact(salePrice)}, escrito en otra línea de este producto.`
      : 'Vacío conserva el precio actual.';
  }

  return (
    <li className={cx('grid grid-cols-2 sm:grid-cols-[minmax(0,2fr)_1fr_1fr_1.3fr_1.2fr] gap-3 items-center border rounded-2xl px-4 py-3', loses ? 'border-red-500' : 'border-line')}>
      <div className="col-span-2 sm:col-span-1 min-w-0">
        <p className="text-xs font-extrabold text-ink truncate">{index + 1}. {name}</p>
        {isNew && <Badge tone="brand">Nuevo</Badge>}
      </div>
      <p className="text-[11px] font-semibold text-ink-soft">
        Costo
        <span className="block text-xs font-extrabold text-ink">{cost === null ? 'Calculando…' : moneyExact(cost)}</span>
      </p>
      <p className="text-[11px] font-semibold text-ink-soft">
        Venta hoy
        <span className="block text-xs font-extrabold text-ink">{!isNew && product ? moneyExact(product.salePrice) : '—'}</span>
        {!isNew && product && <span className="block text-ink-muted">costo {moneyExact(product.purchasePrice)}</span>}
      </p>
      <div>
        <span aria-hidden="true" className="block mb-1 text-[11px] font-semibold text-ink-soft">
          {isNew ? 'Precio de venta' : 'Precio nuevo (opcional)'}
        </span>
        <input
          type="number"
          min="0"
          step="any"
          className={cx(inputClass, loses && 'border-red-400')}
          aria-label={`Precio de venta de ${name}, línea ${index + 1}`}
          placeholder={isNew ? 'Escribe el precio' : 'Precio nuevo'}
          value={isNew ? row.newProduct.salePrice : row.newSalePrice}
          onChange={(e) => onPrice(e.target.value)}
        />
        {note && <span className="block mt-1 text-[11px] text-ink-muted">{note}</span>}
      </div>
      <p className={cx('text-[11px] font-semibold', loses ? 'text-red-500' : 'text-ink-soft')}>
        {loses ? 'Pérdida por unidad' : 'Ganancia por unidad'}
        <span className="block text-xs font-extrabold">
          {gain === null ? '—' : moneyExact(Math.abs(gain.value))}
          {gain !== null && !loses && gain.percent !== null && ` (${gain.percent} %)`}
        </span>
      </p>
    </li>
  );
}
