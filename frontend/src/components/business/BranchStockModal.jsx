import React, { useState } from 'react';
import { Button, Input, Modal, Select } from '../ui';
import { registerBranchMovementApi } from '../../services/businessApi';
import { formatNumber } from '../../utils/format';

/** Entrada o salida de stock de un producto en una sucursal, sin cambiar de sucursal. */
export default function BranchStockModal({ item, onClose, onSaved }) {
  const [movementType, setMovementType] = useState('ENTRY');
  const [quantity, setQuantity] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const amount = Number(quantity);
  const valid = Number.isInteger(amount) && amount > 0;

  const submit = async (e) => {
    e.preventDefault();
    if (!valid || saving) return;
    setSaving(true);
    setError('');
    try {
      await registerBranchMovementApi({
        storeId: item.storeId, productId: item.productId, movementType, quantity: amount, reason: reason.trim() || null,
      });
      onSaved();
    } catch (err) {
      setError(err?.message || 'No se pudo registrar el movimiento.');
      setSaving(false);
    }
  };

  return (
    <Modal
      title={item.name}
      subtitle={`${item.storeName} · stock actual ${formatNumber(item.quantityAvailable)}`}
      onClose={onClose}
      dismissible={false}
      size="sm"
    >
      <form onSubmit={submit} className="space-y-4">
        <Select label="Movimiento" value={movementType} onChange={(e) => setMovementType(e.target.value)}>
          <option value="ENTRY">Entrada</option>
          <option value="EXIT">Salida</option>
        </Select>
        <Input
          label="Cantidad (unidades)" type="number" min="1" step="1" required
          value={quantity} onChange={(e) => setQuantity(e.target.value)}
        />
        <Input label="Motivo" maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
        {error && <p role="alert" className="text-xs font-bold text-red-600 dark:text-red-400">{error}</p>}
        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving} disabled={!valid}>Guardar</Button>
        </div>
      </form>
    </Modal>
  );
}
