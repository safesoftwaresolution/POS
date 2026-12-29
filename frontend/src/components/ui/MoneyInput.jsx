import React from 'react';
import { Field, inputClass } from './Field';
import { cx } from './cx';
import { formatCop } from '../../utils/format';

/**
 * Campo de dinero en pesos colombianos: se ve "10.000" mientras se escribe, pero `value` y `onChange`
 * manejan solo los dígitos ("10000"), que es lo que se envía al backend. `onChange` recibe el string
 * ya limpio, no el evento. Con `decimals` admite centavos: se ve "1.250,25" y `value` es "1250.25".
 */
export default function MoneyInput({ label, hint, error, className, value, onChange, decimals = false, ...rest }) {
  const [whole, cents] = String(value ?? '').split('.');
  const shown = decimals && cents !== undefined ? `${formatCop(whole)},${cents}` : formatCop(value);
  const read = (text) => {
    if (!decimals) return text.replace(/\D/g, '');
    const [int, ...fraction] = text.replace(/[^\d,]/g, '').split(',');
    return fraction.length ? `${int || '0'}.${fraction.join('').slice(0, 2)}` : int;
  };
  const control = (
    <input
      {...rest}
      type="text"
      inputMode={decimals ? 'decimal' : 'numeric'}
      autoComplete="off"
      value={shown}
      onChange={(e) => onChange(read(e.target.value))}
      className={cx(inputClass, error && 'border-red-400', className)}
    />
  );
  if (!label && !hint && !error) return control;
  return <Field label={label} hint={hint} error={error}>{control}</Field>;
}
