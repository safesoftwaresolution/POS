import React from 'react';
import InvoicePriceRow from './InvoicePriceRow';
import { Select } from '../../ui';
import { moneyExact } from '../../../utils/format';
import { priceSummary } from '../../../utils/invoiceSteps';

const plural = (count, one, many) => `${count} ${count === 1 ? one : many}`;

/** Último paso: los precios de venta contra el costo, y cuánto se va a registrar frente a la factura. */
export default function InvoicePricesStep({
  draft, rows, costs, total, busy, costIncludesTax, productFor, salePriceFor, onRowsChange, onCostRuleChange,
}) {
  const { missing, losing } = priceSummary(rows, costs, productFor);
  const received = rows.map((row, index) => ({ row, index })).filter(({ row }) => !row.excluded);
  const differs = total !== null && draft.total !== null && Math.abs(total - draft.total) >= 0.01;

  const setPrice = (index, value) => onRowsChange((current) => current.map((row, i) => {
    if (i !== index) return row;
    return row.mode === 'new'
      ? { ...row, touched: true, newProduct: { ...row.newProduct, salePrice: value } }
      : { ...row, touched: true, newSalePrice: value };
  }));

  return (
    <div className="space-y-4">
      <Select
        label="Costo que guarda tu tienda"
        hint="Se aplica a las compras nuevas; los descuentos siempre se restan."
        value={String(costIncludesTax)}
        disabled={busy}
        onChange={(e) => onCostRuleChange(e.target.value === 'true')}
      >
        <option value="true">Con IVA</option>
        <option value="false">Sin IVA</option>
      </Select>

      <div aria-live="polite" className="flex flex-wrap gap-x-4 text-xs font-extrabold">
        {missing > 0 && <p className="text-ink">{plural(missing, 'producto nuevo sin precio', 'productos nuevos sin precio')}</p>}
        {losing > 0 && <p className="text-red-500">{plural(losing, 'línea con pérdida', 'líneas con pérdida')}</p>}
        {missing === 0 && losing === 0 && costs && <p className="text-ink">Los precios están completos.</p>}
      </div>

      <ul className="space-y-2">
        {received.map(({ row, index }) => (
          <InvoicePriceRow
            key={index}
            index={index}
            row={row}
            product={row.mode === 'existing' ? productFor(row) : null}
            cost={costs?.[index] ?? null}
            salePrice={salePriceFor(row)}
            onPrice={(value) => setPrice(index, value)}
          />
        ))}
      </ul>

      <div className="border-t border-line pt-3 space-y-1 text-right">
        {draft.total !== null && <p className="text-xs font-bold text-ink-soft">Total en la factura: {moneyExact(draft.total)}</p>}
        <p className="text-sm font-extrabold text-ink">
          Total que se registrará: {total === null ? 'Calculando…' : moneyExact(total)}
        </p>
        {differs && (
          <p className="text-[11px] font-semibold text-amber-700 dark:text-amber-400">
            Los totales no coinciden. Puede deberse al redondeo del costo, a la regla de IVA o a líneas que no ingresan;
            si no es así, revisa los valores contra la factura.
          </p>
        )}
      </div>
    </div>
  );
}
