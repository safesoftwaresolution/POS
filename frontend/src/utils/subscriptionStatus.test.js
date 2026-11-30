import { describe, expect, it } from 'vitest';
import {
  billingCycleLabel,
  daysLeft,
  planRequestStatusLabel,
  subscriptionBanner,
  subscriptionKindLabel,
  subscriptionStatusLabel,
  toIsoDate,
} from './subscriptionStatus';

const NOW = new Date(2026, 11, 1, 15, 30); // 2026-12-01 15:30 local

describe('daysLeft', () => {
  it('counts calendar days until the end of the period', () => {
    expect(daysLeft('2026-12-04T10:00:00', NOW)).toBe(3);
    expect(daysLeft('2026-12-02T00:00:00', NOW)).toBe(1);
  });
  it('is 0 when the period ends later today, even before the current hour', () => {
    expect(daysLeft('2026-12-01T23:59:59', NOW)).toBe(0);
    expect(daysLeft('2026-12-01T08:00:00', NOW)).toBe(0);
  });
  it('is never negative and handles a missing date', () => {
    expect(daysLeft('2026-11-28T10:00:00', NOW)).toBe(0);
    expect(daysLeft(null, NOW)).toBeNull();
  });
});

describe('labels', () => {
  it('translates every status, kind, cycle and request status', () => {
    expect(subscriptionStatusLabel('TRIALING')).toBe('En prueba');
    expect(subscriptionStatusLabel('ACTIVE')).toBe('Activa');
    expect(subscriptionStatusLabel('PAST_DUE')).toBe('En gracia');
    expect(subscriptionStatusLabel('READ_ONLY')).toBe('Solo lectura');
    expect(subscriptionKindLabel('TRIAL')).toBe('Prueba');
    expect(subscriptionKindLabel('PAID')).toBe('Pagada');
    expect(subscriptionKindLabel('COURTESY')).toBe('Cortesía');
    expect(billingCycleLabel('MONTHLY')).toBe('Mensual');
    expect(billingCycleLabel('YEARLY')).toBe('Anual');
    expect(planRequestStatusLabel('PENDING')).toBe('Pendiente');
    expect(planRequestStatusLabel('APPROVED')).toBe('Aprobada');
    expect(planRequestStatusLabel('REJECTED')).toBe('Rechazada');
    expect(planRequestStatusLabel('CANCELED')).toBe('Cancelada');
  });
  it('falls back to the raw code or a dash', () => {
    expect(subscriptionStatusLabel('WEIRD')).toBe('WEIRD');
    expect(billingCycleLabel(null)).toBe('—');
  });
});

describe('subscriptionBanner', () => {
  it('returns nothing for ACTIVE or no subscription', () => {
    expect(subscriptionBanner({ status: 'ACTIVE' }, NOW)).toBeNull();
    expect(subscriptionBanner(null, NOW)).toBeNull();
  });
  it('words the trial with the days left (plural, singular, today)', () => {
    const at = (end) => subscriptionBanner({ status: 'TRIALING', currentPeriodEnd: end }, NOW);
    expect(at('2026-12-04T10:00:00')).toEqual({ tone: 'warning', text: 'Estás en el período de prueba: te quedan 3 días.' });
    expect(at('2026-12-02T10:00:00').text).toBe('Estás en el período de prueba: te quedan 1 día.');
    expect(at('2026-12-01T23:59:59').text).toBe('Tu período de prueba vence hoy.');
  });
  it('words the grace period with the grace end date', () => {
    const banner = subscriptionBanner({ status: 'PAST_DUE', graceEndsAt: '2026-12-04T23:59:59' }, NOW);
    expect(banner.tone).toBe('warning');
    expect(banner.text).toMatch(/^Tu plan venció\. Tienes hasta el .*4.* para renovarlo antes de que el local quede en solo lectura\.$/);
  });
  it('words read-only as danger', () => {
    expect(subscriptionBanner({ status: 'READ_ONLY' }, NOW)).toEqual({
      tone: 'danger',
      text: 'Tu local está en solo lectura: puedes consultar tu información, pero no registrar operaciones.',
    });
  });
});

describe('toIsoDate', () => {
  it('formats the date part of an ISO date-time and ignores empty values', () => {
    expect(toIsoDate('2027-01-31T23:59:59')).toBe('2027-01-31');
    expect(toIsoDate(null)).toBe('');
  });
});
