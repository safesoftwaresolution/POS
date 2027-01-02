import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Users } from 'lucide-react';
import { getMyPlansApi } from '../services/storesApi';
import { getUserQuotaApi } from '../services/usersApi';
import { getMySubscriptionApi } from '../services/subscriptionsApi';
import { getDocumentQuotaApi } from '../services/billingApi';
import DocumentQuotaUsage from '../components/invoicing/DocumentQuotaUsage';
import ChoosePlanModal from '../components/plans/ChoosePlanModal';
import PendingPlanRequest from '../components/plans/PendingPlanRequest';
import PlanCard from '../components/plans/PlanCard';
import { Badge, Card, EmptyState, PageHeader } from '../components/ui';
import { cx } from '../components/ui/cx';
import useLoad from '../hooks/useLoad';
import usePlanPaymentReturn from '../hooks/usePlanPaymentReturn';
import { formatLongDate } from '../utils/format';
import { hasPrice, PLAN_CYCLES } from '../utils/planPrice';
import {
  billingCycleLabel, subscriptionKindLabel, subscriptionStatusLabel, subscriptionStatusTone,
} from '../utils/subscriptionStatus';

const NOTICE_TONES = {
  success: 'bg-emerald-50 dark:bg-emerald-950/30 text-emerald-700 dark:text-emerald-400 border-emerald-200 dark:border-emerald-800/40',
  error: 'bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border-red-200 dark:border-red-800/40',
};

/** Plan, status and usage of the store in one place. */
function CurrentPlan({ name, subscription, quota }) {
  return (
    <Card className="flex flex-wrap items-center justify-between gap-x-8 gap-y-3">
      <div className="space-y-1">
        <p className="text-xs font-bold text-ink-muted">Tu plan</p>
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-xl font-black text-ink">{name || 'Sin plan'}</h2>
          {subscription && (
            <>
              <Badge tone={subscriptionStatusTone(subscription.status)}>{subscriptionStatusLabel(subscription.status)}</Badge>
              {/* "En prueba" already says it is a trial. */}
              {subscription.kind !== 'TRIAL' && <Badge>{subscriptionKindLabel(subscription.kind)}</Badge>}
            </>
          )}
        </div>
      </div>
      <div className="space-y-1 text-xs font-bold text-ink-soft">
        {subscription && (
          <p>
            {subscription.kind === 'COURTESY' || !subscription.currentPeriodEnd
              ? 'Sin vencimiento'
              : `Vence el ${formatLongDate(subscription.currentPeriodEnd)}`}
          </p>
        )}
        {quota && (
          <p className="flex items-center gap-2">
            <Users className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{`${quota.activeUsers} de ${quota.maxActiveUsers} usuarios activos`}</span>
          </p>
        )}
      </div>
    </Card>
  );
}

function CycleToggle({ value, onChange }) {
  return (
    <div role="group" aria-label="Ver precios por período" className="inline-flex p-1 rounded-2xl border border-line bg-card">
      {PLAN_CYCLES.map((cycle) => (
        <button
          key={cycle.value}
          type="button"
          aria-pressed={value === cycle.value}
          onClick={() => onChange(cycle.value)}
          className={cx(
            'px-4 py-2 rounded-xl text-xs font-bold cursor-pointer transition-all',
            value === cycle.value ? 'bg-solid text-solid-ink' : 'text-ink-soft hover:text-ink',
          )}
        >
          {billingCycleLabel(cycle.value)}
        </button>
      ))}
    </div>
  );
}

export default function PlanBento() {
  const { data, loading, error, reload } = useLoad(
    async () => {
      const [catalog, quota, subscription, documentQuota] = await Promise.all([
        getMyPlansApi(),
        getUserQuotaApi().catch(() => null),
        getMySubscriptionApi().catch(() => null),
        getDocumentQuotaApi().catch(() => null),
      ]);
      return {
        currentPlanCode: catalog.currentPlanCode, plans: catalog.plans || [], quota, subscription, documentQuota,
      };
    },
    [],
    // The request is approved from the back office: refresh so the store sees it without reloading.
    { initial: { currentPlanCode: null, plans: [], quota: null, subscription: null, documentQuota: null }, autoRefresh: true },
  );
    const { currentPlanCode, plans, quota, subscription, documentQuota } = data;
  const current = plans.find((p) => p.code === currentPlanCode);
  const pendingRequest = subscription?.pendingRequest ?? null;
  const onlineAvailable = subscription?.onlinePaymentAvailable === true;
  const pricedCycles = PLAN_CYCLES.filter((c) => plans.some((p) => hasPrice(p[c.field])));
  const [chosenCycle, setChosenCycle] = useState(null);
  const cycle = chosenCycle ?? pricedCycles[0]?.value ?? 'MONTHLY';
  const [choosing, setChoosing] = useState(null);
  const { checking, notice } = usePlanPaymentReturn(reload);

  // "Back" from Wompi can restore this page exactly as it was left (still "Abriendo Wompi..."): load it again.
  useEffect(() => {
    const onPageShow = (event) => { if (event.persisted) window.location.reload(); };
    window.addEventListener('pageshow', onPageShow);
    return () => window.removeEventListener('pageshow', onPageShow);
  }, []);

  return (
    <div className="space-y-6">
      <PageHeader title="Mi plan" subtitle="Consulta tu plan, renuévalo o cámbialo por otro" />

      {checking && <p className="text-xs font-bold text-ink-muted">Verificando tu pago...</p>}
      {notice && (
        <p
          role="status"
          className={cx('p-4 rounded-2xl border text-xs font-bold', NOTICE_TONES[notice.tone] || 'bg-card border-line text-ink-soft')}
        >
          {notice.text}
        </p>
      )}

      {loading ? (
        <div className="py-12 text-center text-xs font-bold text-ink-muted">Consultando planes...</div>
      ) : error ? (
        <p className="py-12 text-center text-xs font-semibold text-red-500">{error}</p>
      ) : (
        <>
          {pendingRequest && !checking && (
            <PendingPlanRequest
              key={pendingRequest.id}
              request={pendingRequest}
              planName={plans.find((p) => p.code === pendingRequest.planCode)?.name || pendingRequest.planCode}
              onlineAvailable={onlineAvailable}
              onChanged={reload}
            />
          )}

          {(current || quota || subscription) && (
            <CurrentPlan name={quota?.planName || current?.name} subscription={subscription} quota={quota} />
          )}

          {documentQuota && (
            <Card>
              <DocumentQuotaUsage quota={documentQuota} />
            </Card>
          )}

          {plans.length === 0 ? (
            <EmptyState icon={Users} title="No hay planes disponibles" description="Aún no se ha publicado el catálogo de planes" />
          ) : (
            <section className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <h2 className="text-base font-extrabold text-ink">Planes disponibles</h2>
                {pricedCycles.length > 1 && <CycleToggle value={cycle} onChange={setChosenCycle} />}
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
                {plans.map((plan) => (
                  <PlanCard
                    key={plan.code}
                    plan={plan}
                    cycle={cycle}
                    isCurrent={plan.code === currentPlanCode}
                    disabled={Boolean(pendingRequest)}
                    onChoose={setChoosing}
                  />
                ))}
              </div>
              {pendingRequest && (
                <p className="text-xs font-medium text-ink-soft">
                  Para elegir otro plan, primero termina o cancela lo que tienes pendiente arriba.
                </p>
              )}
            </section>
          )}

          <p className="text-xs font-semibold text-ink-soft">
            ¿Dudas sobre los planes? Escríbenos a <Link to="/support" className="underline text-ink">soporte</Link>.
          </p>
        </>
      )}

      {choosing && (
        <ChoosePlanModal
          plan={choosing}
          initialCycle={cycle}
          onlineAvailable={onlineAvailable}
          onClose={() => setChoosing(null)}
          onRequested={() => { setChoosing(null); reload(); }}
        />
      )}
    </div>
  );
}
