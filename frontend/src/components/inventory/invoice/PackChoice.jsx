import React from 'react';
import { cx } from '../../ui/cx';
import { packOptions } from '../../../utils/invoiceImport';

const cop = (value) => `$${Number(value).toLocaleString('es-CO', { maximumFractionDigits: 2 })}`;

/** La descripción menciona un empaque: la persona elige si cada cantidad es una unidad o el paquete completo. */
export default function PackChoice({ row, product, adjustsAmounts, onChoose }) {
  return (
    <div className="space-y-2 p-3 rounded-2xl border border-dashed border-line">
      <p className="text-[11px] font-bold text-ink">
        La descripción menciona un empaque de {row.packSize}. ¿Cómo entra al inventario?
      </p>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2" role="radiogroup" aria-label="Cómo entra el empaque">
        {packOptions(row).map((option) => {
          const selected = row.unitsPerPackage === String(option.units);
          const aboveSalePrice = product && option.unitValue !== null && option.unitValue > product.salePrice;
          return (
            <button
              key={option.units}
              type="button"
              role="radio"
              aria-checked={selected}
              onClick={() => onChoose(String(option.units))}
              className={cx(
                'text-left p-3 rounded-2xl border cursor-pointer transition-colors',
                selected ? 'border-brand bg-brand/10' : 'border-line bg-page hover:border-line-strong',
              )}
            >
              <span className="block text-xs font-extrabold text-ink">
                {option.units === 1 ? 'No multiplicar' : `Cada uno trae ${option.units}`}
              </span>
              {option.totalUnits !== null && (
                <span className="block text-[11px] font-semibold text-ink-soft">
                  {option.totalUnits === 1 ? 'Entra 1 unidad' : `Entran ${option.totalUnits} unidades`}
                  {option.unitValue !== null && ` a ${cop(option.unitValue)} cada una`}
                </span>
              )}
              {aboveSalePrice && (
                <span className="block text-[11px] font-bold text-amber-700 dark:text-amber-400">
                  Queda por encima de tu precio de venta
                </span>
              )}
            </button>
          );
        })}
      </div>
      {product && (
        <p className="text-[11px] text-ink-muted">
          Tu producto hoy: costo {cop(product.purchasePrice ?? 0)} · venta {cop(product.salePrice ?? 0)}
        </p>
      )}
      {adjustsAmounts && (
        <p className="text-[11px] text-ink-muted">Valores de la factura, antes de ajustar IVA o el descuento general.</p>
      )}
    </div>
  );
}
