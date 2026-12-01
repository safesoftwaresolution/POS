import React from 'react';
import { Input } from '../../ui';
import { cx } from '../../ui/cx';
import { moneyExact } from '../../../utils/format';
import { gainOf } from '../../../utils/invoiceImport';

/**
 * El costo por unidad de la línea y el precio de venta, que siempre escribe la persona. En un producto existente
 * el campo vacío conserva el precio actual.
 */
export default function LinePrice({ row, product, cost, salePrice, onNewPrice, onExistingPrice }) {
  const isNew = row.mode === 'new';
  const gain = gainOf(salePrice, cost);
  const loses = gain !== null && gain.value < 0;
  // Un precio escrito vale para todas las líneas del producto: la que sigue vacía no conserva el actual.
  const fromAnotherLine = !isNew && row.newSalePrice === '' && product !== null && salePrice !== product.salePrice;
  const keepHint = fromAnotherLine
    ? `Se aplicará ${moneyExact(salePrice)}, escrito en otra línea de este producto.`
    : 'Déjalo vacío para conservar el precio actual.';

  return (
    <div className={cx('grid grid-cols-1 sm:grid-cols-2 gap-3 p-3 rounded-2xl border', loses ? 'border-red-500' : 'border-line')}>
      <div className="space-y-1 text-[11px] font-semibold text-ink-soft">
        <p className="text-xs font-extrabold text-ink">
          {cost === null ? 'Costo por unidad: sin calcular' : `Costo por unidad: ${moneyExact(cost)}`}
        </p>
        {!isNew && product && (
          <p>Hoy: costo {moneyExact(product.purchasePrice)} · venta {moneyExact(product.salePrice)}</p>
        )}
        {gain && !loses && (
          <p>
            Ganancia por unidad: {moneyExact(gain.value)}
            {gain.percent !== null && ` (${gain.percent} % sobre el costo)`}
          </p>
        )}
        {loses && (
          <p role="alert" className="font-bold text-red-500">
            El precio de venta {moneyExact(salePrice)} queda por debajo del costo.
          </p>
        )}
      </div>
      <Input
        label={isNew ? 'Precio de venta por unidad' : 'Nuevo precio de venta (opcional)'}
        hint={isNew ? undefined : keepHint}
        type="number"
        min="0"
        step="any"
        value={isNew ? row.newProduct.salePrice : row.newSalePrice}
        onChange={(e) => (isNew ? onNewPrice : onExistingPrice)(e.target.value)}
      />
    </div>
  );
}
