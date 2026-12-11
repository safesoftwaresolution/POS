import { expect, it } from 'vitest';
import { checkoutAmounts } from './checkout';

it('discounts whole pesos and never beyond the limit', () => {
  const result = checkoutAmounts({ subtotal: 9999, discountPercent: 50, maxDiscountPercent: 10, method: 'CASH', split: null });
  expect(result).toMatchObject({ percent: 10, discount: 999, total: 9000, cashDue: 9000 });
});

it('gives the first method what the second one does not cover, and asks only that much cash', () => {
  const result = checkoutAmounts({ subtotal: 10000, method: 'NEQUI', split: { method: 'CASH', amount: '3000' } });
  expect(result.payments).toEqual([{ paymentMethod: 'NEQUI', amount: 7000 }, { paymentMethod: 'CASH', amount: 3000 }]);
  expect(result).toMatchObject({ splitValid: true, cashDue: 3000 });
});

it('refuses a part that leaves nothing for the other method', () => {
  expect(checkoutAmounts({ subtotal: 10000, method: 'CASH', split: { method: 'NEQUI', amount: 10000 } }).splitValid).toBe(false);
});
