import React, { useState } from 'react';
import { Button, Input, Select } from '../../ui';
import { money } from '../../../utils/format';
import { NEW_SUPPLIER } from '../../../utils/invoiceImport';

/** Los datos generales de la factura: proveedor, número, si los valores incluyen IVA y el descuento general. */
export default function InvoiceHeaderFields({
  draft, header, suppliers, busy, onChange, onSupplierChange, onNumberChange, onNumberBlur,
}) {
  const [asksDiscount, setAsksDiscount] = useState(false);
  const showsDiscount = asksDiscount || Boolean(draft.discount) || header.invoiceDiscount !== '';
  const editSupplier = (patch) => onChange({ ...header, newSupplier: { ...header.newSupplier, ...patch } });

  return (
    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
      <Select
        label="Proveedor"
        hint={draft.supplierName ? `En la factura: ${draft.supplierName}` : undefined}
        value={header.supplierId}
        disabled={busy}
        onChange={(e) => onSupplierChange(e.target.value)}
      >
        <option value="">Elige el proveedor</option>
        <option value={NEW_SUPPLIER}>+ Crear proveedor nuevo</option>
        {suppliers.filter((s) => s.active !== false).map((s) => <option key={s.id} value={s.id}>{s.companyName}</option>)}
      </Select>
      {header.supplierId === NEW_SUPPLIER && (
        <div className="sm:col-span-2 sm:order-last grid grid-cols-1 sm:grid-cols-2 gap-3 p-3 rounded-2xl border border-dashed border-line">
          <p className="sm:col-span-2 text-[11px] font-bold text-ink-soft">
            Este proveedor se creará al confirmar la compra. Revisa sus datos contra la factura.
          </p>
          <Input label="Nombre del proveedor" maxLength={100} value={header.newSupplier.companyName} onChange={(e) => editSupplier({ companyName: e.target.value })} />
          <Input label="NIT" maxLength={50} value={header.newSupplier.taxId} onChange={(e) => editSupplier({ taxId: e.target.value })} />
        </div>
      )}
      <Input label="Número de factura" value={header.invoiceNumber} maxLength={50} onChange={(e) => onNumberChange(e.target.value)} onBlur={onNumberBlur} />
      <Select
        label="Los valores de la factura"
        value={header.amountsIncludeTax === null ? '' : String(header.amountsIncludeTax)}
        onChange={(e) => onChange({ ...header, amountsIncludeTax: e.target.value === '' ? null : e.target.value === 'true' })}
      >
        <option value="">Elige una opción</option>
        <option value="true">Ya incluyen IVA</option>
        <option value="false">No incluyen IVA</option>
      </Select>
      {showsDiscount ? (
        <Input
          label="Descuento general por restar"
          type="number"
          min="0"
          step="any"
          hint={draft.discount ? `La factura muestra ${money(draft.discount)}. Escribe cuánto falta restar (0 si las líneas ya lo restan).` : undefined}
          value={header.invoiceDiscount}
          onChange={(e) => onChange({ ...header, invoiceDiscount: e.target.value })}
        />
      ) : (
        <div className="flex items-end">
          <Button variant="ghost" size="sm" onClick={() => setAsksDiscount(true)}>Agregar descuento general</Button>
        </div>
      )}
    </div>
  );
}
