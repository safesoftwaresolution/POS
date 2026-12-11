import React from 'react';
import { Input, Select } from '../ui';
import MoneyInput from '../ui/MoneyInput';

const money = (value) => `$${Number(value || 0).toLocaleString('es-CO')}`;
const LABEL = 'text-[10px] font-extrabold uppercase tracking-wider text-ink-muted';

/** Ticket discount, in percent, up to what this user may give. */
export function DiscountField({ subtotal, discount, value, max, onChange }) {
  if (!max) return null;
  return (
    <div className="space-y-1.5">
      <label htmlFor="checkout-discount" className={`${LABEL} block`}>Descuento (%) · máximo {max}%</label>
      <Input id="checkout-discount" type="number" min="0" max={max} step="any" inputMode="decimal" placeholder="0"
        value={value} onChange={(e) => onChange(e.target.value)} />
      {discount > 0 && (
        <p className="text-[11px] font-semibold text-ink-soft">Subtotal {money(subtotal)} · descuento −{money(discount)}</p>
      )}
    </div>
  );
}

/** Second payment method of a sale: how much goes through it; the rest goes through the one chosen above. */
export function SplitPayment({ methods, method, split, amounts, onChange }) {
  const others = methods.filter((m) => m.code !== method && m.code !== 'CREDIT');
  if (method === 'CREDIT' || others.length === 0) return null;
  if (!split) {
    return (
      <button type="button" onClick={() => onChange({ method: others[0].code, amount: '' })}
        className="text-[11px] font-extrabold text-brand hover:underline cursor-pointer">
        Pagar con dos medios
      </button>
    );
  }
  const first = amounts[0]?.amount ?? 0;
  return (
    <div className="p-3 rounded-2xl border border-line space-y-2">
      <div className="flex items-center justify-between gap-2">
        <span className={LABEL}>Segundo medio de pago</span>
        <button type="button" onClick={() => onChange(null)} className="text-[11px] font-bold text-ink-soft hover:underline cursor-pointer">
          Quitar
        </button>
      </div>
      <div className="grid grid-cols-2 gap-2">
        <Select aria-label="Segundo medio" value={split.method} onChange={(e) => onChange({ ...split, method: e.target.value })}>
          {others.map((m) => <option key={m.code} value={m.code}>{m.label}</option>)}
        </Select>
        <MoneyInput aria-label="Valor del segundo medio" placeholder="0" value={split.amount}
          onChange={(amount) => onChange({ ...split, amount })} />
      </div>
      <p className="text-[11px] font-semibold text-ink-soft">
        {methods.find((m) => m.code === method)?.label ?? method}: {money(Math.max(first, 0))}
      </p>
    </div>
  );
}
