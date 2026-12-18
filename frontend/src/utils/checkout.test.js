import { expect, it } from 'vitest';
import { checkoutAmounts } from './checkout';

it('discounts whole pesos and never beyond the limit', () => {
  const result = checkoutAmounts({ subtotal: 9999, discountPercent: 50, maxDiscountPercent: 10, method: 'CASH', split: null });
  expect(result).toMatchObject({ percent: 10, discount: 999, total: 9000, cashDue: 9000 });
});

it('gives the first method what the second one does not cover, and asks only that much cash', () => {
  const result = checkoutAmounts({ subtotal: 10000, method: 'NEQUI', split: [{ method: 'CASH', amount: '3000' }] });
  expect(result.payments).toEqual([{ paymentMethod: 'NEQUI', amount: 7000 }, { paymentMethod: 'CASH', amount: 3000 }]);
  expect(result).toMatchObject({ splitValid: true, cashDue: 3000 });
});

it('refuses a part that leaves nothing for the other method', () => {
  expect(checkoutAmounts({ subtotal: 10000, method: 'CASH', split: [{ method: 'NEQUI', amount: 10000 }] }).splitValid).toBe(false);
});

it('takes a promotion off the total', () => {
  const result = checkoutAmounts({ subtotal: 10000, promotionAmount: 2000, method: 'CASH', split: null });
  expect(result).toMatchObject({ manualDiscount: 0, promotionDiscount: 2000, discount: 2000, total: 8000, cashDue: 8000 });
});

it('adds the manual discount on top of the promotion, both over the subtotal', () => {
  const result = checkoutAmounts({ subtotal: 10000, discountPercent: 10, maxDiscountPercent: 10, promotionAmount: 2000, method: 'CASH', split: null });
  expect(result).toMatchObject({ manualDiscount: 1000, promotionDiscount: 2000, discount: 3000, total: 7000 });
});

it('shrinks the manual discount so a promotion never leaves the ticket at zero', () => {
  const result = checkoutAmounts({ subtotal: 10000, discountPercent: 100, maxDiscountPercent: 100, promotionAmount: 2000, method: 'CASH', split: null });
  expect(result).toMatchObject({ manualDiscount: 7999, discount: 9999, total: 1 });
});

it('splits the payment over the total after the promotion', () => {
  const result = checkoutAmounts({ subtotal: 10000, promotionAmount: 2000, method: 'NEQUI', split: [{ method: 'CASH', amount: '3000' }] });
  expect(result.payments).toEqual([{ paymentMethod: 'NEQUI', amount: 5000 }, { paymentMethod: 'CASH', amount: 3000 }]);
});

it('keeps the manual discount alone when there is no promotion', () => {
  const result = checkoutAmounts({ subtotal: 9999, discountPercent: 50, maxDiscountPercent: 10, method: 'CASH', split: null });
  expect(result).toMatchObject({ manualDiscount: 999, promotionDiscount: 0, discount: 999, total: 9000 });
});

it('combines a promotion with cents, the seller cap and a split payment', () => {
  const result = checkoutAmounts({
    subtotal: 1234.56, promotionAmount: 234.56,
    discountPercent: 50, maxDiscountPercent: 10,
    method: 'CASH', split: [{ method: 'NEQUI', amount: 77 }],
  });
  expect(result).toMatchObject({
    manualDiscount: 123, promotionDiscount: 234.56,
    discount: 357.56, total: 877, cashDue: 800, splitValid: true,
  });
  expect(result.payments).toEqual([
    { paymentMethod: 'CASH', amount: 800 },
    { paymentMethod: 'NEQUI', amount: 77 },
  ]);
});

it('leaves the balance to the second method when the cash given does not cover the total', () => {
  // 8.000 in cash on 16.700: the 8.700 left goes to the method chosen, without typing it.
  const result = checkoutAmounts({ subtotal: 16700, method: 'CASH', cashGiven: 8000, split: [{ method: 'NEQUI', amount: '' }] });
  expect(result.payments).toEqual([{ paymentMethod: 'CASH', amount: 8000 }, { paymentMethod: 'NEQUI', amount: 8700 }]);
  expect(result).toMatchObject({ splitValid: true, cashDue: 8000 });
});

it('does not accept a balance part while the cash already covers the total or nothing was given', () => {
  const covered = checkoutAmounts({ subtotal: 16700, method: 'CASH', cashGiven: 20000, split: [{ method: 'NEQUI', amount: '' }] });
  expect(covered.splitValid).toBe(false);
  const nothing = checkoutAmounts({ subtotal: 16700, method: 'CASH', cashGiven: 0, split: [{ method: 'NEQUI', amount: '' }] });
  expect(nothing.splitValid).toBe(false);
});

it('splits over three methods: typed parts first, the balance last, and the first method keeps the rest', () => {
  const result = checkoutAmounts({
    subtotal: 20000, method: 'CASH', cashGiven: 5000,
    split: [{ method: 'NEQUI', amount: '7000' }, { method: 'CARD', amount: '' }],
  });
  expect(result.payments).toEqual([
    { paymentMethod: 'CASH', amount: 5000 }, { paymentMethod: 'NEQUI', amount: 7000 }, { paymentMethod: 'CARD', amount: 8000 },
  ]);
  expect(result.splitValid).toBe(true);
});

it('refuses a repeated method, a credit part and more than five parts', () => {
  const repeated = checkoutAmounts({ subtotal: 10000, method: 'CASH', split: [{ method: 'CASH', amount: '1000' }] });
  expect(repeated.splitValid).toBe(false);
  const twice = checkoutAmounts({ subtotal: 10000, method: 'CASH', split: [{ method: 'NEQUI', amount: '1000' }, { method: 'NEQUI', amount: '1000' }] });
  expect(twice.splitValid).toBe(false);
  const credit = checkoutAmounts({ subtotal: 10000, method: 'CASH', split: [{ method: 'CREDIT', amount: '1000' }] });
  expect(credit.splitValid).toBe(false);
  const many = checkoutAmounts({
    subtotal: 10000, method: 'CASH',
    split: ['A', 'B', 'C', 'D', 'E'].map((method) => ({ method, amount: '100' })),
  });
  expect(many.splitValid).toBe(false);
});

it('needs a typed amount for a part when the first method is not cash', () => {
  const result = checkoutAmounts({ subtotal: 10000, method: 'NEQUI', split: [{ method: 'CASH', amount: '' }] });
  expect(result.splitValid).toBe(false);
});
