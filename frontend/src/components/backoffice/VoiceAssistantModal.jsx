import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import { Badge, Button, Modal } from '../ui';
import {
  getStoreVoiceAssistantApi, setStoreVoiceAssistantApi,
} from '../../services/backoffice/storesApi';

/** Activa o desactiva el asistente de caja para un local. El cambio se aplica al instante. */
export default function VoiceAssistantModal({ store, onClose }) {
  const { data, loading, error, reload } = useLoad(() => getStoreVoiceAssistantApi(store.id), [store.id], { initial: null });
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState('');

  const toggle = async () => {
    setBusy(true);
    setFailure('');
    try {
      await setStoreVoiceAssistantApi(store.id, !data.enabled);
      await reload();
    } catch (err) {
      setFailure(err.message || 'No se pudo cambiar la activación.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title="Asistente de caja"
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
          <Badge tone={data.enabled ? 'success' : 'neutral'}>{data.enabled ? 'Activado' : 'Desactivado'}</Badge>
          <p className="text-xs text-ink-soft">
            Permite armar el ticket en el punto de venta hablando o escribiendo. Lo que se dice se envía a un proveedor de
            inteligencia artificial. El asistente nunca registra ni cobra la venta.
          </p>
          {!data.serverEnabled && (
            <p className="text-xs font-bold text-amber-700 dark:text-amber-400">
              El asistente está apagado en el servidor: ninguna tienda podrá usarlo hasta que se encienda.
            </p>
          )}
        </>
      )}
    </Modal>
  );
}
