import React, { useState } from 'react';
import { Button, Field, Input, Modal, MoneyInput, Select } from '../ui';
import { MOVEMENT_CATEGORIES } from '../../utils/finance';
import { addCashMovementApi } from '../../services/cashRegisterApi';

const TYPES = [['OUT', 'Sacar efectivo'], ['IN', 'Meter efectivo']];

/** Registra dinero que sale o entra del cajón por fuera de las ventas, para que el cierre cuadre. */
export default function CashMovementModal({ onClose, onSaved }) {
  const [type, setType] = useState('OUT');
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [category, setCategory] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError('');
    try {
      onSaved(await addCashMovementApi({ type, amount: Number(amount) || 0, reason: reason.trim(), category: type === 'OUT' ? category : '' }));
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      title="Entrada o salida de efectivo"
      subtitle="Lo que muevas del cajón sin ser una venta"
      onClose={onClose}
      dismissible={false}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={saving}>Cancelar</Button>
          <Button type="submit" form="cash-movement-form" loading={saving} disabled={!(Number(amount) > 0) || !reason.trim()}>
            Registrar
          </Button>
        </>
      )}
    >
      <form id="cash-movement-form" onSubmit={submit} className="space-y-4">
        <div className="grid grid-cols-2 gap-2">
          {TYPES.map(([value, label]) => (
            <Button key={value} variant={type === value ? 'primary' : 'outline'} aria-pressed={type === value} onClick={() => setType(value)}>
              {label}
            </Button>
          ))}
        </div>
        <Field label="Valor">
          <MoneyInput autoFocus value={amount} onChange={setAmount} placeholder="0" />
        </Field>
        <Field label="Motivo">
          <Input value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} placeholder="Ej: pago del domicilio" />
        </Field>
        {type === 'OUT' && (
          <Field label="Categoría del gasto" hint="Queda como egreso en Finanzas">
            <Select value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">Salida de caja</option>
              {MOVEMENT_CATEGORIES.EXPENSE.map((c) => <option key={c} value={c}>{c}</option>)}
            </Select>
          </Field>
        )}
        {error && <p role="alert" className="text-[11px] font-semibold text-red-500">{error}</p>}
      </form>
    </Modal>
  );
}
