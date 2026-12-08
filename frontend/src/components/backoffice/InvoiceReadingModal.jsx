import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import { Badge, Button, Modal } from '../ui';
import {
  getStoreInvoiceReadingApi, setStoreInvoiceReadingApi,
} from '../../services/backoffice/storesApi';

/** Activa o desactiva la lectura de facturas con IA para un local. El cambio se aplica al instante. */
export default function InvoiceReadingModal({ store, onClose }) {
  const { data, loading, error, reload } = useLoad(() => getStoreInvoiceReadingApi(store.id), [store.id], { initial: null });
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState('');

  const toggle = async () => {
    setBusy(true);
    setFailure('');
    try {
      await setStoreInvoiceReadingApi(store.id, !data.enabled);
      await reload();
    } catch (err) {
      setFailure(err.message || 'No se pudo cambiar la activación.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title="Lectura de facturas con IA"
      subtitle={store.name}
      onClose={onClose}
      footer={data && (
        <Button onClick={toggle} loading={busy} variant={data.enabled ? 'danger' : 'solid'}>
          {data.enabled ? 'Desactivar para esta tienda' : 'Activar para esta tienda'}
        </Button>
      )}
    >
      {loading && <p className="text-xs font-semibold text-ink-muted">Cargando...</p>}
      {(error || failure) && (
        <p role="alert" className="text-xs font-bold text-red-500">{failure || 'No se pudo consultar la activación.'}</p>
      )}
      {data && (
        <>
          <Badge tone={data.enabled ? 'success' : 'neutral'}>{data.enabled ? 'Activada' : 'Desactivada'}</Badge>
          <p className="text-xs text-ink-soft">
            Permite que el administrador de la tienda ingrese mercancía desde las fotos de una factura. Las fotos se
            envían a un proveedor de inteligencia artificial para leerlas. Las facturas ya guardadas se pueden consultar
            aunque se desactive.
          </p>
          {!data.serverEnabled && (
            <p className="text-xs font-bold text-amber-700 dark:text-amber-400">
              La función está apagada en el servidor: ninguna tienda podrá usarla hasta que se encienda.
            </p>
          )}
        </>
      )}
    </Modal>
  );
}
