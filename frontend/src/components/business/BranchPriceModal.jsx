import React, { useState } from 'react';
import { Button, Input, Modal } from '../ui';
import { updateBranchPricesApi } from '../../services/businessApi';

/** Costo y precio de venta de un producto en una sucursal, sin cambiar de sucursal. */
export default function BranchPriceModal({ item, onClose, onSaved }) {
  const [purchasePrice, setPurchasePrice] = useState(String(item.purchasePrice ?? ''));
  const [salePrice, setSalePrice] = useState(String(item.salePrice ?? ''));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const cost = Number(purchasePrice);
  const sale = Number(salePrice);
  const filled = purchasePrice !== '' && salePrice !== '' && cost >= 0 && sale >= 0;
  const underCost = filled && sale < cost;

  const submit = async (e) => {
    e.preventDefault();
    if (!filled || underCost || saving) return;
    setSaving(true);
    setError('');
    try {
      await updateBranchPricesApi({
        storeId: item.storeId, productId: item.productId, purchasePrice: cost, salePrice: sale,
      });
      onSaved();
    } catch (err) {
      setError(err?.message || 'No se pudieron guardar los precios.');
      setSaving(false);
    }
  };

  return (
    <Modal title={item.name} subtitle={`${item.storeName} · precios`} onClose={onClose} dismissible={false} size="sm">
      <form onSubmit={submit} className="space-y-4">
        <Input
          label="Costo" type="number" min="0" step="any" required
          value={purchasePrice} onChange={(e) => setPurchasePrice(e.target.value)}
        />
        <Input
          label="Precio de venta" type="number" min="0" step="any" required
          value={salePrice} onChange={(e) => setSalePrice(e.target.value)}
        />
        {(underCost || error) && (
          <p role="alert" className="text-xs font-bold text-red-600 dark:text-red-400">
            {underCost ? 'El precio de venta no puede ser menor que el costo.' : error}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving} disabled={!filled || underCost}>Guardar</Button>
        </div>
      </form>
    </Modal>
  );
}
