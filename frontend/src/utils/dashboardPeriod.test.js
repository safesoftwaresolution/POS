import { expect, it } from 'vitest';
import { bucketSales, HOURS, periodLabel, previousLabel } from './dashboardPeriod';

const sales = [
  { createdAt: '2026-12-10T09:15:00', totalAmount: 1000 },
  { createdAt: '2026-12-10T09:50:00', totalAmount: 500 },
  { createdAt: '2026-12-10T17:00:00', totalAmount: 200 },
];

it('puts the sales of one day into their hour', () => {
  const hours = bucketSales(sales, HOURS, true);
  expect(hours).toHaveLength(24);
  expect(hours[9]).toEqual({ value: 1500, count: 2 });
  expect(hours[17]).toEqual({ value: 200, count: 1 });
});

it('groups by date over several days and names the period', () => {
  expect(bucketSales(sales, ['2026-12-09', '2026-12-10'], false)[1]).toEqual({ value: 1700, count: 3 });
  expect([periodLabel(1), previousLabel(1)]).toEqual(['hoy', 'ayer']);
  expect([periodLabel(7), previousLabel(7)]).toEqual(['últimos 7 días', '7 días antes']);
});
