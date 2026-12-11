// The money of a checkout: the ticket discount and, when it is paid with two methods, each part.

const cents = (value) => Math.round(value * 100) / 100;

/**
 * `split` is null for a single method, or `{ method, amount }` with what goes through the second one; the first part is
 * the rest. `cashDue` is what the cash handed over has to cover.
 */
export function checkoutAmounts({ subtotal, discountPercent, maxDiscountPercent = 0, method, split }) {
  const percent = Math.min(Math.max(Number(discountPercent) || 0, 0), maxDiscountPercent);
  // Whole pesos, rounded down so a seller never goes past the limit; never the whole ticket.
  const discount = Math.min(Math.floor((subtotal * percent) / 100), Math.max(Math.ceil(subtotal) - 1, 0));
  const total = cents(subtotal - discount);

  if (!split) {
    return { percent, discount, total, payments: null, splitValid: true, cashDue: method === 'CASH' ? total : 0 };
  }
  const second = Number(split.amount) || 0;
  const payments = [
    { paymentMethod: method, amount: cents(total - second) },
    { paymentMethod: split.method, amount: second },
  ];
  const splitValid = method !== 'CREDIT' && Boolean(split.method) && split.method !== method
    && second > 0 && second < total;
  const cashDue = payments.find((p) => p.paymentMethod === 'CASH')?.amount ?? 0;
  return { percent, discount, total, payments, splitValid, cashDue: Math.max(cashDue, 0) };
}
