import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import useDebouncedValue from '../../hooks/useDebouncedValue';
import { Field, Select, inputClass } from '../ui';
import { getCustomersApi } from '../../services/customersApi';
import { getParameterValuesApi } from '../../services/parametersApi';
import asList from '../../utils/asList';
import { paymentLabel } from '../../utils/format';
import CorrectionLinesField from './CorrectionLinesField';

/** The new payment method, customer or lines of a correction; voiding needs no value. */
export default function CorrectionValueField({ type, value, onChange, sale, initialSearch = '' }) {
  const [search, setSearch] = useState(initialSearch);
  const term = useDebouncedValue(search.trim(), 300);

  const { data: methods } = useLoad(
    async () => (await asList(getParameterValuesApi('PAYMENT_METHODS'))).filter((m) => m.active),
    [],
    { initial: [], enabled: type === 'PAYMENT_METHOD' },
  );
  const { data: customers } = useLoad(
    () => asList(getCustomersApi(term)),
    [term],
    { initial: [], enabled: type === 'CUSTOMER' },
  );

  if (type === 'PAYMENT_METHOD') {
    return (
      <Select label="Nuevo método de pago" value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">Elige un método</option>
        {methods.filter((m) => m.code !== sale.paymentMethod && m.code !== 'MIXED')
          .map((m) => <option key={m.code} value={m.code}>{paymentLabel(m.code)}</option>)}
      </Select>
    );
  }

  if (type === 'ITEMS') return <CorrectionLinesField lines={value || []} onChange={onChange} />;

  if (type === 'CUSTOMER') {
    return (
      <Field label="Nuevo cliente">
        <input value={search} onChange={(e) => { setSearch(e.target.value); onChange(''); }}
          placeholder="Buscar por nombre o documento" className={`${inputClass} mb-2`} />
        <select value={value} onChange={(e) => onChange(e.target.value)} className={inputClass}>
          <option value="">Elige un cliente</option>
          {customers.filter((c) => c.id !== sale.customerId && c.active !== false)
            .map((c) => <option key={c.id} value={c.id}>{c.fullName} · {c.identification}</option>)}
        </select>
      </Field>
    );
  }

  return (
    <p className="text-xs font-semibold text-ink-soft">
      La venta quedará anulada: los productos vuelven al inventario y deja de sumar en caja y reportes.
    </p>
  );
}
