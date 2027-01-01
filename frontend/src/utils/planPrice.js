import { money } from './format';

/** Plan price for display: no value → "Precio por definir", 0 → "Gratis", otherwise pesos ("$49.900"). */
export function formatPlanPrice(value) {
  if (value === null || value === undefined || value === '') return 'Precio por definir';
  if (Number(value) === 0) return 'Gratis';
  return money(value);
}

export const hasPrice = (value) => value !== null && value !== undefined && value !== '';

/** Price field of a plan for each billing cycle. */
export const PLAN_CYCLES = [
  { value: 'MONTHLY', field: 'monthlyPrice', suffix: '/mes' },
  { value: 'YEARLY', field: 'yearlyPrice', suffix: '/año' },
];

export const planCyclePrice = (plan, cycle) => plan[PLAN_CYCLES.find((c) => c.value === cycle)?.field];

/** Pesos saved by paying a year at once instead of twelve months; 0 when it saves nothing or a price is missing. */
export function yearlySavings(plan) {
  if (!hasPrice(plan.monthlyPrice) || !hasPrice(plan.yearlyPrice)) return 0;
  return Math.max(0, Number(plan.monthlyPrice) * 12 - Number(plan.yearlyPrice));
}
