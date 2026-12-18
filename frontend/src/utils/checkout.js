// The money of a checkout: the ticket discount and, when it is paid with two methods, each part.

const cents = (value) => Math.round(value * 100) / 100;

/** The most parts a sale can be split in: the same ceiling the server enforces. */
export const MAX_PARTS = 5;

/**
 * `split` is null for a single method, or the other parts `[{ method, amount }]`; the first part is the selected method
 * and gets the rest. A part with a blank amount is the balance (see below). `cashDue` is what the cash handed over has
 * to cover.
 */
export function checkoutAmounts({ subtotal, discountPercent, maxDiscountPercent = 0, promotionAmount = 0, method, split, cashGiven = 0 }) {
  const percent = Math.min(Math.max(Number(discountPercent) || 0, 0), maxDiscountPercent);
  // The promotion (a fixed amount the server also checks) goes first; it is never the whole ticket (see appliedPromotion).
  const promotionDiscount = Math.max(Number(promotionAmount) || 0, 0);
  // Whole pesos, rounded down so a seller never goes past the limit; together with the promotion, never the whole ticket.
  const manualDiscount = Math.min(Math.floor((subtotal * percent) / 100), Math.max(Math.ceil(subtotal) - 1 - promotionDiscount, 0));
  const discount = manualDiscount + promotionDiscount;
  const total = cents(subtotal - discount);
  const base = { percent, manualDiscount, promotionDiscount, discount, total };

  const extras = split ?? [];
  if (extras.length === 0) {
    return { ...base, payments: null, splitValid: true, cashDue: method === 'CASH' ? total : 0 };
  }
  const amounts = extras.map((part) => Number(part.amount) || 0);
  // A part left blank is the balance. With cash first, the cash handed over (up to the total) is the first part and the
  // balance is what is still missing after it and the typed parts; with another method first there is nothing to
  // subtract it from, so the balance stays at zero and the part is refused.
  const balance = extras.findIndex((part) => part.amount === '' || part.amount == null);
  if (balance >= 0 && method === 'CASH') {
    const given = Math.min(Math.max(Number(cashGiven) || 0, 0), total);
    const others = amounts.reduce((sum, value, i) => (i === balance ? sum : sum + value), 0);
    amounts[balance] = Math.max(cents(total - given - others), 0);
  }
  const first = cents(total - amounts.reduce((sum, value) => sum + value, 0));
  const payments = [
    { paymentMethod: method, amount: first },
    ...extras.map((part, i) => ({ paymentMethod: part.method, amount: amounts[i] })),
  ];
  const methods = payments.map((p) => p.paymentMethod);
  const splitValid = payments.length <= MAX_PARTS
    && methods.every(Boolean) && new Set(methods).size === methods.length && !methods.includes('CREDIT')
    && payments.every((p) => p.amount > 0);
  const cashDue = payments.find((p) => p.paymentMethod === 'CASH')?.amount ?? 0;
  return { ...base, payments, splitValid, cashDue: Math.max(cashDue, 0) };
}
