import React, { useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import { approvePlanRequestApi, getReferenceMatchesApi, rejectPlanRequestApi } from '../../services/backoffice/subscriptionsApi';
import { Button, Input, Modal } from '../ui';
import { formatDateTimeFull, money } from '../../utils/format';
import { billingCycleLabel } from '../../utils/subscriptionStatus';

/**
 * Warning shown when the payment reference was already used by approved requests: it never blocks, the person
 * confirms again to approve anyway.
 */
function RepeatedReferenceWarning({ matches }) {
  return (
    <div className="p-3 bg-amber-50 dark:bg-amber-950/30 text-amber-700 dark:text-amber-400 border border-amber-200 dark:border-amber-800/40 rounded-xl text-xs space-y-1">
      <p className="font-bold flex items-center gap-2">
        <AlertTriangle className="w-4 h-4 shrink-0" />
        <span>
          Esta referencia ya se usó en {matches.length} {matches.length === 1 ? 'solicitud aprobada' : 'solicitudes aprobadas'}:
        </span>
      </p>
      <ul className="space-y-0.5 pl-6 list-disc font-semibold">
        {matches.map((m) => (
          <li key={m.requestId}>
            {m.storeName} · {m.planName} {billingCycleLabel(m.billingCycle).toLowerCase()} · aprobada el {formatDateTimeFull(m.reviewedAt)}
          </li>
        ))}
      </ul>
    </div>
  );
}

/**
 * Modal asking for one required text (payment reference or reason); the backend error stays inside.
 * With `findWarnings` (async, receives the text) the first confirmation looks for warnings: if there are any it
 * shows them and waits for a second, explicit confirmation; editing the text clears them.
 */
function ReviewModal({ title, subtitle, label, confirmText, confirmAnywayText, maxLength = 255, danger = false, findWarnings, onClose, onSubmit }) {
  const [value, setValue] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [warnings, setWarnings] = useState(null);

  const change = (text) => {
    setValue(text);
    setWarnings(null);
  };

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      const text = value.trim();
      if (findWarnings && !warnings) {
        const found = await findWarnings(text);
        if (found.length > 0) {
          setWarnings(found);
          return;
        }
      }
      await onSubmit(text);
    } catch (err) {
      setError(err.message || 'No se pudo completar la acción.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title={title}
      subtitle={subtitle}
      onClose={onClose}
      size="sm"
      dismissible={!busy}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={busy}>Cancelar</Button>
          <Button variant={danger ? 'danger' : 'solid'} onClick={submit} disabled={!value.trim()} loading={busy}>
            {warnings ? confirmAnywayText : confirmText}
          </Button>
        </>
      )}
    >
      <Input label={label} value={value} onChange={(e) => change(e.target.value)} maxLength={maxLength} autoFocus />
      {warnings && <RepeatedReferenceWarning matches={warnings} />}
      {error &&<p className="text-xs font-semibold text-red-500">{error}</p>}
    </Modal>
  );
}

/** Approves (payment reference) or rejects (reason) a pending plan request; `onDone` gets the confirmation text. */
export default function PlanRequestReviewModal({ kind, request, onClose, onDone }) {
  const submit = async (text) => {
    if (kind === 'approve') {
      await approvePlanRequestApi(request.id, text);
      onDone(`Solicitud de ${request.storeName} aprobada: el plan ${request.planName} quedó activo.`);
    } else {
      await rejectPlanRequestApi(request.id, text);
      onDone(`Solicitud de ${request.storeName} rechazada.`);
    }
  };

  if (kind === 'approve') {
    return (
      <ReviewModal
        title={`Aprobar solicitud de ${request.storeName}`}
        subtitle={`${request.planName} ${billingCycleLabel(request.billingCycle).toLowerCase()} por ${money(request.amount)}`}
        label="Referencia del pago"
        maxLength={200}
        confirmText="Confirmar aprobación"
        confirmAnywayText="Aprobar de todos modos"
        findWarnings={getReferenceMatchesApi}
        onClose={onClose}
        onSubmit={submit}
      />
    );
  }
  return (
    <ReviewModal
      title={`Rechazar solicitud de ${request.storeName}`}
      label="Motivo"
      confirmText="Confirmar rechazo"
      danger
      onClose={onClose}
      onSubmit={submit}
    />
  );
}
