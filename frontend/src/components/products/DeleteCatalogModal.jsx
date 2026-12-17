import React, { useState } from 'react';
import useStoreTemplate from '../../hooks/useStoreTemplate';
import { resetCatalogApi } from '../../services/productsApi';
import { Button, Input, Modal } from '../ui';

/** Deletes every product of the active store, with its history, after the administrator types the store name. */
export default function DeleteCatalogModal({ onClose, onDone }) {
  const { storeName } = useStoreTemplate();
  const [confirmName, setConfirmName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const matches = !!storeName && confirmName.trim().toLowerCase() === storeName.trim().toLowerCase();

  const remove = async () => {
    setBusy(true);
    setError('');
    try {
      await resetCatalogApi(confirmName.trim());
      onDone();
    } catch (err) {
      setError(err.message || 'No se pudieron eliminar los productos.');
      setBusy(false);
    }
  };

  return (
    <Modal
      title="Eliminar todos los productos"
      subtitle={storeName}
      onClose={busy ? undefined : onClose}
      dismissible={false}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={busy}>Cancelar</Button>
          <Button variant="danger" onClick={remove} disabled={!matches} loading={busy}>Eliminar todo</Button>
        </>
      )}
    >
      <p className="text-xs text-ink-soft leading-relaxed">
        Se borran los productos, el inventario, los combos y <span className="font-bold text-ink">todo el historial</span>:
        ventas, devoluciones, compras, turnos de caja y movimientos de fiado (los saldos quedan en 0).{' '}
        <span className="font-bold text-ink">No se puede deshacer.</span> Clientes, proveedores, subcategorías y
        configuración no cambian.
      </p>
      <p className="text-xs text-ink-soft leading-relaxed">
        Si quieres volver a cargarlos, descarga antes la plantilla «con mis productos» y súbela pronto: las fotos que
        ningún producto use se eliminan en la limpieza nocturna.
      </p>
      <Input
        label="Escribe el nombre del local para confirmar"
        aria-label="Nombre del local"
        value={confirmName}
        onChange={(e) => setConfirmName(e.target.value)}
        placeholder={storeName || ''}
      />
      {error && <p className="text-xs font-semibold text-red-500">{error}</p>}
    </Modal>
  );
}
