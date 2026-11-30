import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import { getStoreSubscriptionApi, setStoreSubscriptionApi } from '../../services/backoffice/subscriptionsApi';
import { Badge, Button, Input, Modal } from '../ui';
import { formatLongDate } from '../../utils/format';
import {
  subscriptionKindLabel, subscriptionStatusLabel, subscriptionStatusTone,
} from '../../utils/subscriptionStatus';

// A store without a subscription answers 404: that is a normal state here, not an error.
const loadSubscription = (storeId) => async () => {
  try {
    return await getStoreSubscriptionApi(storeId);
  } catch (err) {
    if (err?.status === 404) return null;
    throw err;
  }
};

/** Back office modal: shows the subscription of a store and sets its period end (date) or leaves it as courtesy. */
export default function StoreSubscriptionModal({ store, onClose }) {
  const { data: subscription, loading, error, setData } = useLoad(loadSubscription(store.id), [store.id], { initial: null });
  const [date, setDate] = useState('');
  const [courtesy, setCourtesy] = useState(false);
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [saveError, setSaveError] = useState('');

  const canSave = Boolean(reason.trim()) && (courtesy || Boolean(date));

  const save = async () => {
    setBusy(true);
    setSaveError('');
    try {
      const updated = await setStoreSubscriptionApi(store.id, {
        currentPeriodEnd: courtesy ? null : date,
        reason: reason.trim(),
      });
      setData(updated);
      setReason('');
    } catch (err) {
      setSaveError(err.message || 'No se pudo guardar la suscripción.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title={`Suscripción de ${store.name}`}
      onClose={onClose}
      size="sm"
      dismissible={!busy}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={busy}>Cerrar</Button>
          <Button onClick={save} disabled={!canSave || loading} loading={busy}>Guardar</Button>
        </>
      )}
    >
      {loading ? (
        <p className="text-xs font-bold text-ink-muted">Cargando...</p>
      ) : error ? (
        <p className="text-xs font-semibold text-red-500">{error}</p>
      ) : subscription ? (
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2 text-xs font-bold text-ink-soft">
          <Badge tone={subscriptionStatusTone(subscription.status)}>{subscriptionStatusLabel(subscription.status)}</Badge>
          <Badge>{subscriptionKindLabel(subscription.kind)}</Badge>
          <span>Plan <span className="text-ink">{subscription.planCode}</span></span>
          <span>
            {subscription.currentPeriodEnd ? `Período hasta ${formatLongDate(subscription.currentPeriodEnd)}` : 'Sin vencimiento'}
          </span>
        </div>
      ) : (
        <p className="text-xs font-semibold text-ink-soft">Este local aún no tiene suscripción.</p>
      )}

      <div className="space-y-3 pt-2">
        <Input label="Vence el" type="date" value={date} onChange={(e) => setDate(e.target.value)} disabled={courtesy} />
        <label className="flex items-center gap-2 text-xs font-bold text-ink-soft cursor-pointer">
          <input type="checkbox" checked={courtesy} onChange={(e) => setCourtesy(e.target.checked)} />
          Cortesía (sin vencimiento)
        </label>
        <Input label="Motivo" value={reason} onChange={(e) => setReason(e.target.value)} maxLength={255} />
        {saveError && <p className="text-xs font-semibold text-red-500">{saveError}</p>}
      </div>
    </Modal>
  );
}
