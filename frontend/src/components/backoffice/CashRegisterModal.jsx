import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import { Badge, Button, Modal } from '../ui';
import { getStoreCashRegisterApi, setStoreCashRegisterApi } from '../../services/backoffice/storesApi';

/** Exige o no que quien vende tenga su caja abierta en un local. El cambio se aplica al instante. */
export default function CashRegisterModal({ store, onClose }) {
  const { data, loading, error, reload } = useLoad(() => getStoreCashRegisterApi(store.id), [store.id], { initial: null });
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState('');

  const toggle = async () => {
    setBusy(true);
    setFailure('');
    try {
      await setStoreCashRegisterApi(store.id, !data.required);
      await reload();
    } catch (err) {
      setFailure(err.message || 'No se pudo cambiar la activación.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title="Caja obligatoria"
      subtitle={store.name}
      onClose={onClose}
      footer={data && (
        <Button onClick={toggle} loading={busy} variant={data.required ? 'danger' : 'solid'}>
          {data.required ? 'Dejar de exigirla' : 'Exigirla en esta tienda'}
        </Button>
      )}
    >
      {loading && <p className="text-xs font-semibold text-ink-muted">Cargando...</p>}
      {(error || failure) && (
        <p role="alert" className="text-xs font-bold text-red-500">{failure || 'No se pudo consultar la activación.'}</p>
      )}
      {data && (
        <>
          <Badge tone={data.required ? 'success' : 'neutral'}>{data.required ? 'Obligatoria' : 'Opcional'}</Badge>
          <p className="text-xs text-ink-soft">
            Con la caja obligatoria nadie puede vender ni cobrar abonos en efectivo sin abrir antes su turno de caja.
            Cada usuario cuenta su fondo al abrir y el efectivo al cerrar. Las ventas anteriores no cambian.
          </p>
        </>
      )}
    </Modal>
  );
}
