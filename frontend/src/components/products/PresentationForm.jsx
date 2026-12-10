import React from 'react';
import { Button, Input, MoneyInput } from '../ui';
import { canSavePresentation, presentationProblem } from '../../utils/presentations';

/**
 * The inline form of one presentation (name, units, price, barcode). Presentational only: whoever renders it decides
 * what saving means (an API call when editing a product, a draft when creating one). It says what is missing instead
 * of only disabling the button.
 */
export default function PresentationForm({ value, onChange, onSave, onCancel, saving = false, unitPurchasePrice = 0, saveLabel = 'Guardar' }) {
  const problem = presentationProblem(value, unitPurchasePrice);
  // The one problem worth a warning color (the price is under the cost); the rest are fields still to fill in.
  const belowCost = problem !== null && canSavePresentation(value);

  return (
    <div className="space-y-2.5 rounded-xl bg-page p-2.5">
      <div className="grid grid-cols-2 gap-2">
        <Input
          label="Nombre"
          placeholder="Ej. Caja x12"
          maxLength={60}
          value={value.name}
          onChange={(e) => onChange({ ...value, name: e.target.value })}
        />
        <Input
          label="Unidades que trae"
          placeholder="Ej. 12"
          inputMode="numeric"
          value={value.unitsPerPresentation}
          onChange={(e) => onChange({ ...value, unitsPerPresentation: e.target.value.replace(/\D/g, '').slice(0, 5) })}
        />
        <MoneyInput
          label="Precio del paquete"
          placeholder="Ej. 30.000"
          value={value.salePrice}
          onChange={(salePrice) => onChange({ ...value, salePrice: salePrice.slice(0, 10) })}
        />
        <Input
          label="Código (opcional)"
          className="font-mono"
          placeholder="Sin código"
          maxLength={50}
          value={value.barcode}
          onChange={(e) => onChange({ ...value, barcode: e.target.value })}
        />
      </div>
      <p className={`text-[11px] ${belowCost ? 'font-semibold text-amber-600 dark:text-amber-400' : 'text-ink-muted'}`}>
        {problem ?? 'Sin código propio, el paquete se vende tocándolo en el punto de venta; descuenta del mismo stock.'}
      </p>
      <div className="flex gap-2">
        <Button size="sm" disabled={problem !== null || saving} onClick={onSave}>{saveLabel}</Button>
        <Button size="sm" variant="soft" disabled={saving} onClick={onCancel}>Cancelar</Button>
      </div>
    </div>
  );
}
