import React, { useState } from 'react';
import { resetBackofficeStoreSalesApi } from '../../services/backoffice/storesApi';
import { Button, Input, Modal } from '../ui';

/** Back office modal: deletes a store's sales after the SUPER_ADMIN types the store name. */
export default function ResetSalesModal({ store, onClose, onDone }) {
  const [confirmName, setConfirmName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const matches = confirmName.trim().toLowerCase() === (store.name || '').trim().toLowerCase();

  const reset = async () => {
    setBusy(true);
    setError('');
    try {
      await resetBackofficeStoreSalesApi(store.id, confirmName.trim());
      onDone();
    } catch (err) {
      setError(err.message || 'No se pudieron reiniciar las ventas.');
      setBusy(false);
    }
  };

  return (
    <Modal
      title={`Reiniciar ventas de ${store.name}`}
      onClose={onClose}
      dismissible={!busy}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={busy}>Cancelar</Button>
          <Button variant="danger" onClick={reset} disabled={!matches} loading={busy}>Reiniciar ventas</Button>
        </>
      )}
    >
      <p className="text-xs text-ink-soft leading-relaxed">
        Se borran las ventas, devoluciones, correcciones, turnos de caja, movimientos de fiado (los saldos quedan en 0) y
        las facturas de prueba. <span className="font-bold text-ink">No se puede deshacer.</span> Productos, stock,
        clientes, proveedores, compras y configuración no cambian. Si hay documentos ante la DIAN en producción no se
        permite.
      </p>
      <Input
        label="Escribe el nombre del local para confirmar"
        aria-label="Nombre del local"
        value={confirmName}
        onChange={(e) => setConfirmName(e.target.value)}
        placeholder={store.name}
      />
      {error && <p className="text-xs font-semibold text-red-500">{error}</p>}
    </Modal>
  );
}
