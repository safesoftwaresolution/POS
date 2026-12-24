import React, { useState } from 'react';
import { Button, Modal, Select, Field, inputClass } from '../ui';
import { requestSaleCorrectionApi } from '../../services/salesApi';
import { money, paymentLabel } from '../../utils/format';
import { CORRECTION_TYPES } from '../../constants/saleCorrections';
import CorrectionValueField from './CorrectionValueField';
import { toItemCommands, toLines, validLines } from '../../utils/correctionLines';

/** Asks the administrator to correct a sale; nothing changes until the request is approved. */
export default function ReportSaleModal({ sale, onClose, onSent }) {
  const [type, setType] = useState('PAYMENT_METHOD');
  const [value, setValue] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const changeType = (next) => { setType(next); setValue(next === 'ITEMS' ? toLines(sale.items) : ''); setError(''); };
  const invalid = !reason.trim() || (type === 'ITEMS' ? !validLines(value || []) : type !== 'VOID' && !value);
  // The parts of a split sale cannot follow a new total: it is voided and rung up again.
  const types = CORRECTION_TYPES.filter((t) => t.id !== 'ITEMS' || sale.paymentMethod !== 'MIXED');

  const submit = async (e) => {
    e.preventDefault();
    if (invalid) return;
    setSaving(true);
    setError('');
    try {
      await requestSaleCorrectionApi(sale.id, {
        type,
        reason: reason.trim(),
        paymentMethod: type === 'PAYMENT_METHOD' ? value : null,
        customerId: type === 'CUSTOMER' ? Number(value) : null,
        items: type === 'ITEMS' ? toItemCommands(value) : null,
      });
      onSent();
    } catch (err) {
      setError(err.message);
      setSaving(false);
    }
  };

  return (
    <Modal
      title={`Reportar venta ${sale.invoiceNumber}`}
      subtitle={`${sale.customerName} · ${paymentLabel(sale.paymentMethod)} · ${money(sale.totalAmount)}`}
      onClose={onClose}
      dismissible={false}
    >
      <form onSubmit={submit} className="space-y-4">
        <Select label="¿Qué hay que hacer?" value={type} onChange={(e) => changeType(e.target.value)}>
          {types.map((t) => <option key={t.id} value={t.id}>{t.label}</option>)}
        </Select>

        <CorrectionValueField type={type} value={value} onChange={setValue} sale={sale} />

        <Field label="Motivo">
          <textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={3} maxLength={500}
            placeholder="Explica qué pasó" className={inputClass} />
        </Field>

        {error && <p className="text-xs font-bold text-red-600">{error}</p>}

        <div className="flex justify-end gap-2">
          <Button variant="soft" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving} disabled={invalid}>Enviar a revisión</Button>
        </div>
      </form>
    </Modal>
  );
}
