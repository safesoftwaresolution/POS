import { formatLongDate } from './format';

const DAY_MS = 24 * 60 * 60 * 1000;
const startOfDay = (date) => new Date(date.getFullYear(), date.getMonth(), date.getDate());

/** Calendar days from today until the end of the period (0 = ends today, never negative); null without a date. */
export function daysLeft(periodEnd, now = new Date()) {
  if (!periodEnd) return null;
  const diff = Math.round((startOfDay(new Date(periodEnd)) - startOfDay(now)) / DAY_MS);
  return Math.max(0, diff);
}

const label = (map) => (code) => (code == null || code === '' ? '—' : map[code] || code);

export const subscriptionStatusLabel = label({
  TRIALING: 'En prueba', ACTIVE: 'Activa', PAST_DUE: 'En gracia', READ_ONLY: 'Solo lectura',
});
export const subscriptionKindLabel = label({ TRIAL: 'Prueba', PAID: 'Pagada', COURTESY: 'Cortesía' });
export const billingCycleLabel = label({ MONTHLY: 'Mensual', YEARLY: 'Anual' });
export const planRequestStatusLabel = label({
  PENDING: 'Pendiente', APPROVED: 'Aprobada', REJECTED: 'Rechazada', CANCELED: 'Cancelada',
});

/** Tone of the status badge for a subscription status. */
export const subscriptionStatusTone = (status) => (
  { TRIALING: 'warning', ACTIVE: 'success', PAST_DUE: 'warning', READ_ONLY: 'danger' }[status] || 'neutral'
);

/** Tone of the badge for a plan request status. */
export const planRequestStatusTone = (status) => (
  { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELED: 'neutral' }[status] || 'neutral'
);

/** Store-wide notice for a subscription: `{ tone, text }`, or null when nothing has to be shown. */
export function subscriptionBanner(subscription, now = new Date()) {
  if (!subscription) return null;
  switch (subscription.status) {
    case 'TRIALING': {
      const days = daysLeft(subscription.currentPeriodEnd, now);
      if (days === null) return null;
      const text = days === 0
        ? 'Tu período de prueba vence hoy.'
        : `Estás en el período de prueba: te quedan ${days} ${days === 1 ? 'día' : 'días'}.`;
      return { tone: 'warning', text };
    }
    case 'PAST_DUE':
      return {
        tone: 'warning',
        text: `Tu plan venció. Tienes hasta el ${formatLongDate(subscription.graceEndsAt)} para renovarlo antes de que el local quede en solo lectura.`,
      };
    case 'READ_ONLY':
      return {
        tone: 'danger',
        text: 'Tu local está en solo lectura: puedes consultar tu información, pero no registrar operaciones.',
      };
    default:
      return null;
  }
}

/** "YYYY-MM-DD" from an ISO date or date-time ('' without a value), for `<input type="date">`. */
export const toIsoDate = (iso) => (iso ? String(iso).slice(0, 10) : '');

/** How the store chose to pay a plan request; the ones without the field were sent to support. */
export const paymentChannelLabel = (channel) => (channel === 'ONLINE' ? 'En línea' : 'Con soporte');
