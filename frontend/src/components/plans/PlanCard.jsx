import React from 'react';
import { Check, Minus } from 'lucide-react';
import { Badge, Button } from '../ui';
import { cx } from '../ui/cx';
import { money } from '../../utils/format';
import { planDocumentsLabel, planExtraPacks, planPacksLabel } from '../../utils/planCatalog';
import { formatPlanPrice, hasPrice, PLAN_CYCLES, planCyclePrice, yearlySavings } from '../../utils/planPrice';
import { billingCycleLabel } from '../../utils/subscriptionStatus';

function Feature({ included = true, children }) {
  const Icon = included ? Check : Minus;
  return (
    <li className={cx('flex items-start gap-2 text-xs font-medium', included ? 'text-ink-soft' : 'text-ink-muted')}>
      <Icon className={cx('w-4 h-4 shrink-0', included && 'text-emerald-500')} aria-hidden="true" />
      <span>{children}</span>
    </li>
  );
}

/** One plan of the catalog with its price for the chosen cycle. */
export default function PlanCard({ plan, cycle, isCurrent, disabled, onChoose }) {
  const price = planCyclePrice(plan, cycle);
  const priced = hasPrice(price);
  const otherCycle = PLAN_CYCLES.find((c) => c.value !== cycle && hasPrice(plan[c.field]));
  const savings = cycle === 'YEARLY' ? yearlySavings(plan) : 0;
  const billing = plan.billingIncluded === true;

  return (
    <div
      data-plan={plan.code}
      className={cx('p-6 bg-card rounded-3xl border flex flex-col gap-5 shadow-xs', isCurrent ? 'border-brand' : 'border-line')}
    >
      <div className="flex items-center justify-between gap-3">
        <h3 className="font-extrabold text-base text-ink">{plan.name}</h3>
        {isCurrent && <Badge tone="brand">Plan actual</Badge>}
      </div>

      <div className="min-h-16">
        <p className="flex items-baseline gap-1">
          <span className={cx('font-black text-ink tabular-nums', priced ? 'text-3xl' : 'text-base')}>{formatPlanPrice(price)}</span>
          {priced && Number(price) !== 0 && (
            <span className="text-xs font-semibold text-ink-muted">{PLAN_CYCLES.find((c) => c.value === cycle).suffix}</span>
          )}
        </p>
        {savings > 0 && (
          <p className="mt-1 text-xs font-bold text-emerald-600 dark:text-emerald-400">{`Ahorras ${money(savings)} al año`}</p>
        )}
        {!priced && otherCycle && (
          <p className="mt-1 text-xs font-medium text-ink-soft">{`Disponible en pago ${billingCycleLabel(otherCycle.value).toLowerCase()}`}</p>
        )}
      </div>

      <ul className="space-y-2.5 flex-1">
        <Feature>{`Hasta ${plan.maxActiveUsers} usuarios activos (administrador incluido)`}</Feature>
        {billing ? (
          <Feature>{`Facturación electrónica: ${planDocumentsLabel(plan).toLowerCase()}`}</Feature>
        ) : (
          <Feature included={false}>Sin facturación electrónica</Feature>
        )}
        {planExtraPacks(plan).length > 0 && <Feature>{planPacksLabel(plan)}</Feature>}
      </ul>

      <Button
        variant={isCurrent ? 'brand' : 'solid'}
        className="w-full"
        disabled={disabled || (!priced && !otherCycle)}
        onClick={() => onChoose(plan)}
      >
        {isCurrent ? 'Renovar este plan' : 'Elegir este plan'}
      </Button>
    </div>
  );
}
