import React from 'react';
import { Button, inputClass } from '../ui';
import { canSavePresentation, minPresentationPrice } from '../../utils/presentations';

/**
 * The inline form of one presentation (name, units, price, barcode). Presentational only: whoever renders it decides
 * what saving means (an API call when editing a product, a draft when creating one).
 */
export default function PresentationForm({ value, onChange, onSave, onCancel, saving = false, unitPurchasePrice = 0, saveLabel = 'Guardar' }) {
  const units = Number(value.unitsPerPresentation);
  const price = Number(value.salePrice);
  const minPrice = minPresentationPrice(unitPurchasePrice, units);

  return (
    <div className="space-y-2 rounded-xl bg-page p-2.5">
      <div className="grid grid-cols-2 gap-2">
        <input
          className={inputClass}
          aria-label="Nombre"
          placeholder="Paquete x20"
          maxLength={60}
          value={value.name}
          onChange={(e) => onChange({ ...value, name: e.target.value })}
        />
        <input
          className={inputClass}
          aria-label="Unidades por presentación"
          placeholder="Unidades"
          inputMode="numeric"
          value={value.unitsPerPresentation}
          onChange={(e) => onChange({ ...value, unitsPerPresentation: e.target.value.replace(/\D/g, '').slice(0, 5) })}
        />
        <input
          className={inputClass}
          aria-label="Precio de venta"
          placeholder="Precio"
          inputMode="numeric"
          value={value.salePrice}
          onChange={(e) => onChange({ ...value, salePrice: e.target.value.replace(/\D/g, '').slice(0, 10) })}
        />
        <input
          className={`${inputClass} font-mono`}
          aria-label="Código de barras"
          placeholder="Código de barras (opcional)"
          maxLength={50}
          value={value.barcode}
          onChange={(e) => onChange({ ...value, barcode: e.target.value })}
        />
      </div>
      {units >= 2 && minPrice > 0 && price > 0 && price < minPrice && (
        <p className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">
          El precio no puede ser menor que el costo de {units} unidades (${minPrice.toLocaleString('es-CO')}).
        </p>
      )}
      <div className="flex gap-2">
        <Button size="sm" disabled={!canSavePresentation(value) || saving} onClick={onSave}>{saveLabel}</Button>
        <Button size="sm" variant="soft" disabled={saving} onClick={onCancel}>Cancelar</Button>
      </div>
    </div>
  );
}
