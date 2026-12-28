import React from 'react';
import { Input, Select } from '../ui';
import MoneyInput from '../ui/MoneyInput';
import { MAX_PARTS } from '../../utils/checkout';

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

/** Methods a sale can still use: never credit (it cannot be combined) and none twice. */
const freeMethods = (methods, used) => methods.filter((m) => m.code !== 'CREDIT' && !used.includes(m.code));

/**
 * The cash handed over does not cover the total: shows what is missing and offers the methods for the balance, so the
 * cashier does not have to open the split first.
 */
export function CashShortfall({ methods, method, missing, onPick }) {
  const options = freeMethods(methods, [method]);
  if (options.length === 0) return null;
  return (
    <div className="p-3 rounded-2xl border border-brand/30 bg-brand/5 space-y-2">
      <p className="text-[11px] font-extrabold text-ink">Falta {money(missing)}: ¿con qué medio se paga el saldo?</p>
      <div className="flex flex-wrap gap-1.5">
        {options.map((m) => (
          <button key={m.code} type="button" onClick={() => onPick(m.code)}
            className="px-3 py-1.5 rounded-xl text-xs font-bold border border-line bg-card text-ink hover:border-brand cursor-pointer">
            {m.label}
          </button>
        ))}
      </div>
    </div>
  );
}

/**
 * The other payment methods of a sale, each with its amount. A part left blank is the balance: what remains after the
 * cash handed over and the other parts. The method chosen above gets whatever is left over.
 */
export function SplitPayment({ methods, method, split, amounts, onChange }) {
  const extras = split ?? [];
  const label = (code) => methods.find((m) => m.code === code)?.label ?? code;
  const free = freeMethods(methods, [method, ...extras.map((p) => p.method)]);
  if (method === 'CREDIT' || (extras.length === 0 && free.length === 0)) return null;
  if (extras.length === 0) {
    return (
      <button type="button" onClick={() => onChange([{ method: free[0].code, amount: '' }])}
        className="text-[11px] font-extrabold text-brand hover:underline cursor-pointer">
        Pagar con varios medios
      </button>
    );
  }
  const setPart = (index, change) => onChange(extras.map((p, i) => (i === index ? { ...p, ...change } : p)));
  const remove = (index) => onChange(extras.length === 1 ? null : extras.filter((_, i) => i !== index));
  // Before adding another part, the balance of the last one becomes a typed amount: only one part can be the balance.
  const add = () => onChange([
    ...extras.map((p, i) => (p.amount === '' && amounts[i + 1]?.amount > 0 ? { ...p, amount: amounts[i + 1].amount } : p)),
    { method: free[0].code, amount: '' },
  ]);
  return (
    <div className="p-3 rounded-2xl border border-line space-y-2">
      <div className="flex items-center justify-between gap-2">
        <span className={LABEL}>Medios de pago</span>
        <button type="button" onClick={() => onChange(null)} className="text-[11px] font-bold text-ink-soft hover:underline cursor-pointer">
          Quitar todos
        </button>
      </div>
      <p className="text-[11px] font-semibold text-ink-soft">{label(method)}: {money(Math.max(amounts[0]?.amount ?? 0, 0))}</p>
      {extras.map((part, i) => (
        <div key={i} className="grid grid-cols-[1fr_1fr_auto] gap-2 items-center">
          <Select aria-label={`Medio ${i + 2}`} value={part.method} onChange={(e) => setPart(i, { method: e.target.value })}>
            {[...freeMethods(methods, [method, ...extras.filter((_, j) => j !== i).map((p) => p.method)])]
              .map((m) => <option key={m.code} value={m.code}>{m.label}</option>)}
          </Select>
          <MoneyInput aria-label={`Valor del medio ${i + 2}`}
            placeholder={part.amount === '' && amounts[i + 1]?.amount > 0 ? Number(amounts[i + 1].amount).toLocaleString('es-CO') : '0'}
            value={part.amount} onChange={(amount) => setPart(i, { amount })} />
          <button type="button" aria-label={`Quitar ${label(part.method)}`} onClick={() => remove(i)}
            className="px-2 text-ink-soft hover:text-ink font-black cursor-pointer">×</button>
        </div>
      ))}
      {extras.length + 1 < MAX_PARTS && free.length > 0 && (
        <button type="button" onClick={add} className="text-[11px] font-extrabold text-brand hover:underline cursor-pointer">
          Agregar otro medio
        </button>
      )}
    </div>
  );
}
