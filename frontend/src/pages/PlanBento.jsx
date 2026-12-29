import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Users } from 'lucide-react';
import { getMyPlansApi } from '../services/storesApi';
import { getUserQuotaApi } from '../services/usersApi';
import {
  cancelPlanRequestApi, createPlanRequestApi, getMySubscriptionApi, startPlanCheckoutApi,
} from '../services/subscriptionsApi';
import { getDocumentQuotaApi } from '../services/billingApi';
import DocumentQuotaUsage from '../components/invoicing/DocumentQuotaUsage';
import { Badge, Button, Card, EmptyState, Modal, PageHeader } from '../components/ui';
import useLoad from '../hooks/useLoad';
import usePlanPaymentReturn from '../hooks/usePlanPaymentReturn';
import useModal from '../hooks/useModal';
import { formatPlanPrice } from '../utils/planPrice';
import { planDocumentsLabel, planPacksLabel } from '../utils/planCatalog';
import { formatLongDate, money } from '../utils/format';
import {
  billingCycleLabel, subscriptionKindLabel, subscriptionStatusLabel, subscriptionStatusTone,
} from '../utils/subscriptionStatus';

const hasPrice = (value) => value !== null && value !== undefined && value !== '';

function PriceLine({ value, suffix }) {
  return (
    <p className="text-sm font-bold text-ink">
      {formatPlanPrice(value)}
      {hasPrice(value) && Number(value) !== 0 && <span className="text-xs font-semibold text-ink-muted">{suffix}</span>}
    </p>
  );
}

const CYCLES = [
  { value: 'MONTHLY', field: 'monthlyPrice' },
  { value: 'YEARLY', field: 'yearlyPrice' },
];

/** Modal to choose the billing cycle of a plan request; keeps the backend error (409, 400) inside. */
function RequestPlanModal({ plan, onClose, onRequested }) {
  const firstPriced = CYCLES.find((c) => hasPrice(plan[c.field]));
  const [cycle, setCycle] = useState(firstPriced?.value ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      await createPlanRequestApi({ planCode: plan.code, billingCycle: cycle });
      onRequested();
    } catch (err) {
      setError(err.message || 'No se pudo enviar la solicitud.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      title={`Solicitar el plan ${plan.name}`}
      subtitle="Elige cada cuánto quieres pagarlo"
      onClose={onClose}
      size="sm"
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={busy}>Cancelar</Button>
          <Button onClick={submit} disabled={!cycle} loading={busy}>Enviar solicitud</Button>
        </>
      )}
    >
      <div className="space-y-2">
        {CYCLES.map(({ value, field }) => {
          const priced = hasPrice(plan[field]);
          return (
            <label
              key={value}
              className={`flex items-center justify-between gap-3 px-4 py-3 rounded-2xl border border-line text-xs font-bold ${priced ? 'cursor-pointer' : 'opacity-60'}`}
            >
              <span className="flex items-center gap-2 text-ink">
                <input
                  type="radio"
                  name="billingCycle"
                  value={value}
                  checked={cycle === value}
                  disabled={!priced}
                  onChange={() => setCycle(value)}
                />
                {billingCycleLabel(value)}
              </span>
              <span className="text-ink-soft">{formatPlanPrice(plan[field])}</span>
            </label>
          );
        })}
      </div>
      {error && <p className="text-xs font-semibold text-red-500">{error}</p>}
    </Modal>
  );
}

export default function PlanBento() {
  const { confirm } = useModal();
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
    { initial: { currentPlanCode: null, plans: [], quota: null, subscription: null, documentQuota: null } },
  );
  const { currentPlanCode, plans, quota, subscription, documentQuota } = data;
  const current = plans.find((p) => p.code === currentPlanCode);
  const pendingRequest = subscription?.pendingRequest ?? null;
  const [requesting, setRequesting] = useState(null);
  const [actionError, setActionError] = useState('');
  const [checkoutError, setCheckoutError] = useState('');
  const [canceling, setCanceling] = useState(false);
  const [paying, setPaying] = useState(false);
  const { checking, notice } = usePlanPaymentReturn(reload);

  const payOnline = async () => {
    setActionError('');
    setCheckoutError('');
    setPaying(true);
    try {
      const { checkoutUrl } = await startPlanCheckoutApi(pendingRequest.id);
      window.location.assign(checkoutUrl);
    } catch (err) {
      setCheckoutError(err.message || 'No se pudo iniciar el pago.');
      setPaying(false);
    }
  };

  const cancelRequest = async () => {
    const ok = await confirm('La solicitud se cancelará y podrás enviar otra cuando quieras.', {
      title: '¿Cancelar la solicitud?',
      confirmText: 'Cancelar solicitud',
    });
    if (!ok) return;
    setActionError('');
    setCheckoutError('');
    setCanceling(true);
    try {
      await cancelPlanRequestApi(pendingRequest.id);
      reload();
    } catch (err) {
      setActionError(err.message || 'No se pudo cancelar la solicitud.');
    } finally {
      setCanceling(false);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader title="Mi plan" subtitle="Consulta el plan de tu local y los planes disponibles" />

      {checking && <p className="text-xs font-bold text-ink-muted">Verificando tu pago...</p>}
      {notice && (
        <p
          role="status"
          className={`text-xs font-semibold ${notice.tone === 'success' ? 'text-emerald-600' : notice.tone === 'error' ? 'text-red-500' : 'text-ink-soft'}`}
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
          {(current || quota) && (
            <div className="px-4 py-3 rounded-2xl border border-line bg-card text-xs font-bold text-ink-soft flex items-center gap-2">
              <Users className="w-4 h-4 shrink-0" />
              <span>
                Plan actual: {quota?.planName || current?.name}
                {quota && <> · <span>{`${quota.activeUsers} de ${quota.maxActiveUsers} usuarios activos`}</span></>}
              </span>
            </div>
          )}

          {subscription && (
            <Card className="flex flex-wrap items-center gap-x-3 gap-y-2 text-xs font-bold text-ink-soft">
              <span className="text-ink">Suscripción</span>
              <Badge tone={subscriptionStatusTone(subscription.status)}>{subscriptionStatusLabel(subscription.status)}</Badge>
              <Badge>{subscriptionKindLabel(subscription.kind)}</Badge>
              <span>
                {subscription.kind === 'COURTESY' || !subscription.currentPeriodEnd
                  ? 'Sin vencimiento'
                  : `Vence el ${formatLongDate(subscription.currentPeriodEnd)}`}
              </span>
            </Card>
          )}

          {documentQuota && (
            <Card>
              <DocumentQuotaUsage quota={documentQuota} />
            </Card>
          )}

          {pendingRequest && (
            <Card className="space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <p className="text-xs font-bold text-ink">
                  {`Solicitud pendiente: ${plans.find((p) => p.code === pendingRequest.planCode)?.name || pendingRequest.planCode} ${billingCycleLabel(pendingRequest.billingCycle).toLowerCase()} por ${money(pendingRequest.amount)}, enviada el ${formatLongDate(pendingRequest.createdAt)}.`}
                </p>
                <div className="flex flex-wrap items-center gap-2">
                  {subscription?.onlinePaymentAvailable === true && (
                    <Button size="sm" onClick={payOnline} loading={paying}>Pagar en línea</Button>
                  )}
                  <Button variant="soft" size="sm" onClick={cancelRequest} loading={canceling} disabled={paying}>Cancelar solicitud</Button>
                </div>
              </div>
              {checkoutError && <p data-testid="checkout-error" className="text-xs font-semibold text-red-500">{checkoutError}</p>}
            </Card>
          )}

          {actionError && <p className="text-xs font-semibold text-red-500">{actionError}</p>}

          {plans.length === 0 ? (
            <EmptyState icon={Users} title="No hay planes disponibles" description="Aún no se ha publicado el catálogo de planes" />
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
              {plans.map((plan) => (
                <div key={plan.code} data-plan={plan.code} className="p-5 bg-card rounded-2xl border border-line space-y-3 shadow-xs">
                  <div className="flex items-center justify-between gap-3">
                    <h3 className="font-extrabold text-sm text-ink">{plan.name}</h3>
                    {plan.code === currentPlanCode && <Badge tone="brand">Plan actual</Badge>}
                  </div>
                  <p className="text-xs font-medium text-ink-soft">
                    {`Hasta ${plan.maxActiveUsers} usuarios activos (administrador incluido)`}
                  </p>
                  <div className="space-y-1">
                    <PriceLine value={plan.monthlyPrice} suffix="/mes" />
                    <PriceLine value={plan.yearlyPrice} suffix="/año" />
                  </div>
                  <div className="space-y-1 text-xs font-medium text-ink-soft">
                    <p>{planDocumentsLabel(plan)}</p>
                    <p>{plan.billingIncluded === true ? 'Facturación incluida' : 'No incluye facturación'}</p>
                    <p>{planPacksLabel(plan)}</p>
                  </div>
                  <Button
                    variant={plan.code === currentPlanCode ? 'solid' : 'outline'}
                    size="sm"
                    disabled={Boolean(pendingRequest)}
                    onClick={() => { setActionError(''); setRequesting(plan); }}
                  >
                    {plan.code === currentPlanCode ? 'Renovar este plan' : 'Solicitar este plan'}
                  </Button>
                </div>
              ))}
            </div>
          )}

          <Card>
            <p className="text-xs font-semibold text-ink-soft">
              Después de solicitar el plan, nuestro equipo te contactará para el pago y lo activará.
              {' '}¿Dudas? Escríbenos a <Link to="/support" className="underline text-ink">soporte</Link>.
            </p>
          </Card>
        </>
      )}

      {requesting && (
        <RequestPlanModal
          plan={requesting}
          onClose={() => setRequesting(null)}
          onRequested={() => { setRequesting(null); reload(); }}
        />
      )}
    </div>
  );
}
