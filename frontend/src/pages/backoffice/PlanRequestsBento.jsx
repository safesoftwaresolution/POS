import React, { useState } from 'react';
import { AlertCircle, AlertTriangle, Check, CheckCircle2, ClipboardList, X } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import {
  approvePlanRequestApi,
  getPlanRequestsApi,
  getReferenceMatchesApi,
  rejectPlanRequestApi,
} from '../../services/backoffice/subscriptionsApi';
import { Badge, Button, Card, EmptyState, Input, Modal, PageHeader, Select } from '../../components/ui';
import Pager from '../../components/ui/Pager';
import PaymentIssues from '../../components/backoffice/PaymentIssues';
import { formatDateTime, formatDateTimeFull, money } from '../../utils/format';
import { billingCycleLabel, paymentChannelLabel, planRequestStatusLabel, planRequestStatusTone } from '../../utils/subscriptionStatus';

const FILTERS = [
  { value: 'PENDING', label: 'Por aprobar', channel: 'SUPPORT' },
  { value: 'APPROVED', label: 'Aprobadas' },
  { value: 'REJECTED', label: 'Rechazadas' },
  { value: 'CANCELED', label: 'Canceladas' },
  { value: 'ONLINE', label: 'Pagos en línea sin terminar', status: 'PENDING', channel: 'ONLINE' },
  { value: 'ALL', label: 'Todas' },
];

const PAGE_SIZE = 20;
const EMPTY_PAGE = { content: [], totalElements: 0, totalPages: 0, number: 0, size: PAGE_SIZE };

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

export default function PlanRequestsBento() {
  const [filterValue, setFilterValue] = useState('PENDING');
  const filter = FILTERS.find((f) => f.value === filterValue);
  const [page, setPage] = useState(0);
  const { data, loading, error, reload } = useLoad(
    () => getPlanRequestsApi(filter.status || filter.value, page, PAGE_SIZE, filter.channel),
    [filter, page],
    { initial: EMPTY_PAGE },
  );
  const [reviewing, setReviewing] = useState(null); // { kind: 'approve' | 'reject', request }
  const [infoMsg, setInfoMsg] = useState('');

  const rows = data.content || [];

  const changeFilter = (value) => {
    setFilterValue(value);
    setPage(0);
  };

  const finish = (message) => {
    setReviewing(null);
    setInfoMsg(message);
    reload();
  };

  const submitReview = async (text) => {
    const { kind, request } = reviewing;
    if (kind === 'approve') {
      await approvePlanRequestApi(request.id, text);
      finish(`Solicitud de ${request.storeName} aprobada: el plan ${request.planName} quedó activo.`);
    } else {
      await rejectPlanRequestApi(request.id, text);
      finish(`Solicitud de ${request.storeName} rechazada.`);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader title="Solicitudes de plan" subtitle="Solicitudes de los locales: aprueba una vez confirmado el pago recibido por fuera" />

      <div className="max-w-xs">
        <Select label="Estado" value={filterValue} onChange={(e) => changeFilter(e.target.value)}>
          {FILTERS.map((f) => <option key={f.value} value={f.value}>{f.label}</option>)}
        </Select>
      </div>

      {filter.channel === 'ONLINE' && (
        <p className="text-xs font-medium text-ink-soft">
          Son pagos que el local no terminó o que Wompi rechazó: no tienes que aprobarlos. El plan se activa solo cuando Wompi confirma el pago.
        </p>
      )}

      {infoMsg && (
        <div className="p-3 bg-emerald-50 dark:bg-emerald-950/30 text-emerald-700 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>{infoMsg}</span>
        </div>
      )}

      {error && (
        <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      <PaymentIssues />

      <Card className="space-y-4">
        {loading ? (
          <div className="py-8 text-center text-xs font-bold text-ink-muted">Cargando...</div>
        ) : rows.length === 0 ? (
          !error && <EmptyState icon={ClipboardList} title="No hay solicitudes" description="No hay solicitudes con este estado" />
        ) : (
          <div className="md:overflow-x-auto md:-mx-2">
            <table className="table-cards w-full text-xs md:min-w-[860px]">
              <thead>
                <tr className="text-left text-[10px] font-extrabold text-ink-muted uppercase">
                  <th className="px-2 py-2">Local</th>
                  <th className="px-2 py-2">Plan</th>
                  <th className="px-2 py-2">Ciclo</th>
                  <th className="px-2 py-2">Monto</th>
                  <th className="px-2 py-2">Fecha</th>
                  <th className="px-2 py-2">Solicitada por</th>
                  <th className="px-2 py-2">Pago</th>
                  <th className="px-2 py-2">Estado</th>
                  <th className="px-2 py-2">Referencia / motivo</th>
                  <th className="px-2 py-2 text-right">Acciones</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => {
                  const unpaidOnline = r.status === 'PENDING' && r.paymentChannel === 'ONLINE';
                  return (
                  <tr key={r.id} className="border-t border-line">
                    <td data-label="" className="px-2 py-3 font-extrabold text-ink">{r.storeName}</td>
                    <td data-label="Plan" className="px-2 py-3 font-semibold text-ink-soft">{r.planName}</td>
                    <td data-label="Ciclo" className="px-2 py-3 text-ink-soft">{billingCycleLabel(r.billingCycle)}</td>
                    <td data-label="Monto" className="px-2 py-3 font-bold text-ink tabular-nums">{money(r.amount)}</td>
                    <td data-label="Fecha" className="px-2 py-3 text-ink-soft">{formatDateTime(r.createdAt)}</td>
                    <td data-label="Solicitada por" className="px-2 py-3 text-ink-soft">{r.requestedBy || '—'}</td>
                    <td data-label="Pago" className="px-2 py-3 text-ink-soft">{paymentChannelLabel(r.paymentChannel)}</td>
                    <td data-label="Estado" className="px-2 py-3">
                      <Badge tone={unpaidOnline ? 'neutral' : planRequestStatusTone(r.status)}>
                        {unpaidOnline ? 'Sin pagar' : planRequestStatusLabel(r.status)}
                      </Badge>
                    </td>
                    <td data-label="Referencia / motivo" className="px-2 py-3 text-ink-soft">
                      {r.paymentReference || r.rejectionReason || '—'}
                    </td>
                    <td data-label="Acciones" className="px-2 py-3 text-right space-x-2">
                      {r.status === 'PENDING' && !unpaidOnline && (
                        <>
                          <Button size="sm" icon={Check} onClick={() => { setInfoMsg(''); setReviewing({ kind: 'approve', request: r }); }}>
                            Aprobar
                          </Button>
                          <Button size="sm" variant="soft" icon={X} onClick={() => { setInfoMsg(''); setReviewing({ kind: 'reject', request: r }); }}>
                            Rechazar
                          </Button>
                        </>
                      )}
                    </td>
                  </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
        <Pager page={page} totalPages={data.totalPages} totalElements={data.totalElements} onChange={setPage} />
      </Card>

      {reviewing?.kind === 'approve' && (
        <ReviewModal
          title={`Aprobar solicitud de ${reviewing.request.storeName}`}
          subtitle={`${reviewing.request.planName} ${billingCycleLabel(reviewing.request.billingCycle).toLowerCase()} por ${money(reviewing.request.amount)}`}
          label="Referencia del pago"
          maxLength={200}
          confirmText="Confirmar aprobación"
          confirmAnywayText="Aprobar de todos modos"
          findWarnings={getReferenceMatchesApi}
          onClose={() => setReviewing(null)}
          onSubmit={submitReview}
        />
      )}
      {reviewing?.kind === 'reject' && (
        <ReviewModal
          title={`Rechazar solicitud de ${reviewing.request.storeName}`}
          label="Motivo"
          confirmText="Confirmar rechazo"
          danger
          onClose={() => setReviewing(null)}
          onSubmit={submitReview}
        />
      )}
    </div>
  );
}
