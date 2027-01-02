import React, { useState } from 'react';
import { AlertCircle, CalendarClock, Check, CheckCircle2, CreditCard, X } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import { changeBackofficeStorePlanApi, getPlansApi, getStorePlanUsageApi } from '../../services/backoffice/storesApi';
import { getSubscriptionsApi } from '../../services/backoffice/subscriptionsApi';
import { Badge, Button, Card, EmptyState, SegmentedControl } from '../ui';
import PlanRequestReviewModal from './PlanRequestReviewModal';
import StoreSubscriptionModal from './StoreSubscriptionModal';
import { formatLongDate, money } from '../../utils/format';
import {
  billingCycleLabel, daysLeft, subscriptionKindLabel, subscriptionStatusLabel, subscriptionStatusTone,
} from '../../utils/subscriptionStatus';

const EXPIRING_DAYS = 7;

const FILTERS = [
  { id: 'ALL', label: 'Todos', matches: () => true },
  { id: 'EXPIRING', label: 'Por vencer', matches: ({ subscription: s }) => isExpiring(s) },
  { id: 'EXPIRED', label: 'Vencidos', matches: ({ subscription: s }) => ['PAST_DUE', 'READ_ONLY'].includes(s?.status) },
  { id: 'PENDING', label: 'Con solicitud', matches: ({ subscription: s }) => Boolean(s?.pendingRequest) },
];

function isExpiring(subscription) {
  if (!subscription?.currentPeriodEnd || !['ACTIVE', 'TRIALING'].includes(subscription.status)) return false;
  return daysLeft(subscription.currentPeriodEnd) <= EXPIRING_DAYS;
}

/**
 * One row per store that owns a plan (a branch runs on its main store's), in the order of the subscriptions
 * (earliest end first); the stores without a subscription go last.
 */
function toRows(usage, subscriptions) {
  const byStore = new Map(subscriptions.map((s, index) => [s.storeId, { subscription: s, index }]));
  const position = (row) => byStore.get(row.storeId)?.index ?? subscriptions.length;
  return usage
    .filter((row) => !row.mainStoreId)
    .sort((a, b) => position(a) - position(b))
    .map((row) => ({
      ...row,
      subscription: byStore.get(row.storeId)?.subscription ?? null,
      branches: usage.filter((other) => other.mainStoreId === row.storeId).length,
    }));
}

function remaining(days) {
  if (days === 0) return 'Vence hoy';
  return days === 1 ? 'Queda 1 día' : `Quedan ${days} días`;
}

function EndDate({ subscription }) {
  if (!subscription) return '—';
  if (!subscription.currentPeriodEnd) return 'Sin vencimiento';
  return (
    <>
      <p className="font-bold text-ink">{formatLongDate(subscription.currentPeriodEnd)}</p>
      {isExpiring(subscription) && (
        <p className="text-[10px] font-bold text-amber-600 dark:text-amber-400">
          {remaining(daysLeft(subscription.currentPeriodEnd))}
        </p>
      )}
    </>
  );
}

/** Plan, end date, users and pending request of every store, with their actions in the row. */
export default function SubscriptionsTable() {
  const { data, loading, error, reload } = useLoad(
    async () => {
      const [plans, usage, subscriptions] = await Promise.all([getPlansApi(), getStorePlanUsageApi(), getSubscriptionsApi()]);
      return { plans, rows: toRows(usage, subscriptions) };
    },
    [],
    { initial: { plans: [], rows: [] }, autoRefresh: true },
  );
  const [filter, setFilter] = useState('ALL');
  const [reviewing, setReviewing] = useState(null); // { kind: 'approve' | 'reject', request }
  const [editingPeriod, setEditingPeriod] = useState(null);
  const [infoMsg, setInfoMsg] = useState('');
  const [actionError, setActionError] = useState('');

  const rows = data.rows.filter(FILTERS.find((f) => f.id === filter).matches);

  const changePlan = async (row, planCode) => {
    setActionError('');
    setInfoMsg('');
    try {
      await changeBackofficeStorePlanApi(row.storeId, planCode);
      reload();
    } catch (err) {
      setActionError(err.message || 'No se pudo cambiar el plan.');
    }
  };

  const review = (kind, request) => {
    setInfoMsg('');
    setReviewing({ kind, request });
  };

  const finishReview = (message) => {
    setReviewing(null);
    setInfoMsg(message);
    reload();
  };

  const closePeriod = () => {
    setEditingPeriod(null);
    reload();
  };

  return (
    <div className="space-y-4">
      <SegmentedControl options={FILTERS} value={filter} onChange={setFilter} ariaLabel="Filtrar locales" wrap />

      {infoMsg && (
        <div className="p-3 bg-emerald-50 dark:bg-emerald-950/30 text-emerald-700 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>{infoMsg}</span>
        </div>
      )}

      {(error || actionError) && (
        <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{actionError || error}</span>
        </div>
      )}

      <Card>
        {loading ? (
          <div className="py-8 text-center text-xs font-bold text-ink-muted">Cargando...</div>
        ) : rows.length === 0 ? (
          !error && <EmptyState icon={CreditCard} title="No hay locales" description="Ningún local cumple este filtro" />
        ) : (
          <div className="md:overflow-x-auto md:-mx-2">
            <table className="table-cards w-full text-xs md:min-w-[640px]">
              <thead>
                <tr className="text-left text-[10px] font-extrabold text-ink-muted uppercase">
                  <th className="px-2 py-2">Local</th>
                  <th className="px-2 py-2">Plan</th>
                  <th className="px-2 py-2">Estado</th>
                  <th className="px-2 py-2">Vence</th>
                  <th className="px-2 py-2">Solicitud</th>
                  <th className="px-2 py-2 text-right">Acciones</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => {
                  const s = row.subscription;
                  const request = s?.pendingRequest;
                  return (
                    <tr key={row.storeId} className="border-t border-line">
                      <td data-label="" className="px-2 py-3">
                        <div>
                          <p className="font-extrabold text-ink">{row.storeName}</p>
                          {row.branches > 0 && (
                            <span className="text-[10px] font-bold text-ink-soft">
                              {row.branches} {row.branches === 1 ? 'sucursal' : 'sucursales'}
                            </span>
                          )}
                        </div>
                      </td>
                      <td data-label="Plan" className="px-2 py-3">
                        <div>
                          <select
                            value={row.planCode}
                            onChange={(e) => changePlan(row, e.target.value)}
                            aria-label={`Plan de ${row.storeName}`}
                            className="text-[10px] font-extrabold px-2 py-1 rounded-full border border-line bg-card text-ink cursor-pointer"
                          >
                            {data.plans.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
                          </select>
                          <p className="mt-1 text-[10px] font-bold text-ink-muted tabular-nums">
                            {row.activeUsers}/{row.maxActiveUsers} usuarios
                          </p>
                        </div>
                      </td>
                      <td data-label="Estado" className="px-2 py-3">
                        <div>
                          <Badge tone={subscriptionStatusTone(s?.status)}>
                            {s ? subscriptionStatusLabel(s.status) : 'Sin suscripción'}
                          </Badge>
                          {s && <p className="mt-1 text-[10px] font-bold text-ink-muted">{subscriptionKindLabel(s.kind)}</p>}
                        </div>
                      </td>
                      <td data-label="Vence" className="px-2 py-3 text-ink-soft"><div><EndDate subscription={s} /></div></td>
                      <td data-label="Solicitud" className="px-2 py-3 text-ink-soft">
                        {request ? (
                          <div className="space-y-1">
                            <p className="font-semibold">
                              {request.planName} {billingCycleLabel(request.billingCycle).toLowerCase()} · {money(request.amount)}
                            </p>
                            {request.paymentChannel === 'ONLINE' ? (
                              <p className="text-[10px] font-bold text-ink-muted">Pago en línea sin terminar</p>
                            ) : (
                              <div className="flex flex-wrap gap-1">
                                <Button size="sm" icon={Check} onClick={() => review('approve', request)}>Aprobar</Button>
                                <Button size="sm" variant="soft" icon={X} onClick={() => review('reject', request)}>Rechazar</Button>
                              </div>
                            )}
                          </div>
                        ) : '—'}
                      </td>
                      <td data-label="Acciones" className="px-2 py-3 text-right">
                        <Button size="sm" variant="soft" icon={CalendarClock} onClick={() => setEditingPeriod({ id: row.storeId, name: row.storeName })}>
                          Vencimiento
                        </Button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {reviewing && (
        <PlanRequestReviewModal {...reviewing} onClose={() => setReviewing(null)} onDone={finishReview} />
      )}
      {editingPeriod && <StoreSubscriptionModal store={editingPeriod} onClose={closePeriod} />}
    </div>
  );
}
