import React, { useState } from 'react';
import { CreditCard, Headset } from 'lucide-react';
import { Modal } from '../ui';
import { cx } from '../ui/cx';
import { createPlanRequestApi, payPlanOnlineApi } from '../../services/subscriptionsApi';
import { formatPlanPrice, hasPrice, PLAN_CYCLES, planCyclePrice } from '../../utils/planPrice';
import { billingCycleLabel } from '../../utils/subscriptionStatus';

function PaymentOption({ icon: Icon, title, description, highlighted, busy, ...rest }) {
  return (
    <button
      type="button"
      className={cx(
        'w-full flex items-start gap-3 p-4 rounded-2xl border text-left transition-all cursor-pointer',
        'disabled:opacity-50 disabled:cursor-not-allowed',
        highlighted ? 'border-brand bg-brand/5 hover:bg-brand/10' : 'border-line hover:border-line-strong',
      )}
      {...rest}
    >
      <Icon className={cx('w-5 h-5 shrink-0', highlighted ? 'text-brand' : 'text-ink-soft')} aria-hidden="true" />
      <span className="space-y-0.5">
        <span className="block text-sm font-extrabold text-ink">{busy || title}</span>
        <span className="block text-xs font-medium text-ink-soft">{description}</span>
      </span>
    </button>
  );
}

/**
 * Last step of choosing a plan: the billing cycle and one of two separate ways to pay it. Paying online goes straight
 * to Wompi; paying with support sends the request to the team. Backend errors stay inside the modal.
 */
export default function ChoosePlanModal({ plan, initialCycle, onlineAvailable, onClose, onRequested }) {
  const [cycle, setCycle] = useState(
    hasPrice(planCyclePrice(plan, initialCycle)) ? initialCycle : PLAN_CYCLES.find((c) => hasPrice(plan[c.field]))?.value,
  );
  const [busy, setBusy] = useState(null); // 'online' | 'support'
  const [error, setError] = useState('');
  const canPayOnline = onlineAvailable && Number(planCyclePrice(plan, cycle)) > 0;

  const run = async (kind, action, fallback) => {
    setBusy(kind);
    setError('');
    try {
      await action({ planCode: plan.code, billingCycle: cycle });
    } catch (err) {
      setError(err.message || fallback);
      setBusy(null);
    }
  };

  const payOnline = () => run('online', async (command) => {
    const { checkoutUrl } = await payPlanOnlineApi(command);
    window.location.assign(checkoutUrl); // stays busy: the browser is leaving the page
  }, 'No se pudo iniciar el pago.');

  const askSupport = () => run('support', async (command) => {
    await createPlanRequestApi(command);
    onRequested();
  }, 'No se pudo enviar la solicitud.');

  return (
    <Modal title={`Plan ${plan.name}`} subtitle="Elige el período y cómo quieres pagarlo" onClose={onClose} dismissible={!busy}>
      <fieldset className="grid grid-cols-2 gap-2" disabled={Boolean(busy)}>
        <legend className="mb-2 text-xs font-bold text-ink-soft">Período</legend>
        {PLAN_CYCLES.map(({ value, field }) => {
          const priced = hasPrice(plan[field]);
          return (
            <label
              key={value}
              className={cx(
                'p-3 rounded-2xl border has-focus-visible:ring-2 has-focus-visible:ring-brand',
                cycle === value ? 'border-brand' : 'border-line',
                priced ? 'cursor-pointer' : 'opacity-60',
              )}
            >
              <input
                type="radio"
                name="billingCycle"
                value={value}
                checked={cycle === value}
                disabled={!priced}
                onChange={() => { setCycle(value); setError(''); }}
                className="sr-only"
              />
              <span className="block text-xs font-bold text-ink-soft">{billingCycleLabel(value)}</span>
              <span className="block text-sm font-extrabold text-ink tabular-nums">{formatPlanPrice(plan[field])}</span>
            </label>
          );
        })}
      </fieldset>

      <div className="space-y-2">
        <p className="text-xs font-bold text-ink-soft">¿Cómo quieres pagar?</p>
        {canPayOnline && (
          <PaymentOption
            icon={CreditCard}
            title="Pagar en línea"
            description="Vas a la página segura de Wompi. Tu plan se activa cuando se confirma el pago."
            highlighted
            busy={busy === 'online' && 'Abriendo Wompi...'}
            disabled={Boolean(busy)}
            onClick={payOnline}
          />
        )}
        <PaymentOption
          icon={Headset}
          title="Pagar con ayuda de soporte"
          description="Enviamos tu solicitud y nuestro equipo te contacta para coordinar el pago y activar el plan."
          busy={busy === 'support' && 'Enviando solicitud...'}
          disabled={Boolean(busy)}
          onClick={askSupport}
        />
      </div>
      {error && <p role="alert" className="text-xs font-semibold text-red-500">{error}</p>}
    </Modal>
  );
}
