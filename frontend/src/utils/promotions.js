// Fixed-amount promotions: form state and the rules the server enforces (mirrored to warn before saving).

export const MAX_NAME_LENGTH = 60;

export const EMPTY_PROMOTION = { id: null, name: '', amount: '', minPurchase: '', validFrom: '', validUntil: '', blockedDates: '' };

/** Form state for a new promotion, or for editing a saved amount without losing cents. */
export function promotionForm(promotion) {
  if (!promotion) return { ...EMPTY_PROMOTION };
  const form = { id: promotion.id, name: promotion.name, amount: String(promotion.amount ?? '') };
  if (promotion.minPurchase == null) return form;
  return {
    ...form, minPurchase: String(promotion.minPurchase), validFrom: promotion.validFrom ?? '',
    validUntil: promotion.validUntil ?? '',
    blockedDates: (promotion.blockedDates ?? []).join(', '),
  };
}

const dates = (text) => String(text ?? '').split(',').map((d) => d.trim()).filter(Boolean);
const isDate = (text) => /^\d{4}-\d{2}-\d{2}$/.test(text) && !Number.isNaN(Date.parse(text));

function voucherProblem(form) {
  const blocked = dates(form.blockedDates);
  const minimum = String(form.minPurchase ?? '').trim();
  if (!minimum) {
    return form.validFrom || form.validUntil || blocked.length ? 'La vigencia y los días sin bono necesitan una compra mínima.' : null;
  }
  if (!/^\d+(?:\.\d{1,2})?$/.test(minimum) || !(Number(minimum) > Number(form.amount))) {
    return 'La compra mínima debe ser mayor que el valor del bono.';
  }
  if (form.validFrom && form.validUntil && form.validFrom > form.validUntil) {
    return 'La fecha inicial no puede ser posterior a la final.';
  }
  return blocked.every(isDate) ? null : 'Escribe los días como AAAA-MM-DD, separados por comas.';
}

const sameName = (a, b) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** First thing to fix before saving, or null. `promotions` are the store's saved ones. */
export function promotionProblem(form, promotions = []) {
  const name = form.name.trim();
  if (!name) return 'Indica el nombre de la promoción.';
  if (name.length > MAX_NAME_LENGTH) return `El nombre admite máximo ${MAX_NAME_LENGTH} caracteres.`;
  if (promotions.some((p) => p.id !== form.id && sameName(p.name, name))) return 'Ya existe una promoción con ese nombre.';
  if (!(Number(form.amount) > 0)) return 'Indica el valor a descontar (mayor que cero).';
  if (!/^\d+(?:\.\d{1,2})?$/.test(String(form.amount))) return 'El valor admite máximo dos decimales.';
  return voucherProblem(form);
}

/** Body for POST/PUT /promotions. */
export function promotionCommand(form) {
  const command = { name: form.name.trim(), amount: Number(form.amount) };
  if (!String(form.minPurchase ?? '').trim()) return command;
  return {
    ...command, minPurchase: Number(form.minPurchase), validFrom: form.validFrom || null, validUntil: form.validUntil || null,
    blockedDates: dates(form.blockedDates),
  };
}

// A voucher is a promotion with a minimum purchase; it may also have a first day, a last day and days on which it is not received.
export const isVoucher = (promotion) => promotion?.minPurchase != null;

/** Today in the till's own clock, as the server writes dates. */
export function localToday(now = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

const pesos = (value) => `$${Number(value).toLocaleString('es-CO')}`;

/** Why the ticket cannot take this voucher, or null. The server checks the same before recording the sale. */
export function voucherBlock(voucher, subtotal, { today = localToday(), hasLinePromotion = false } = {}) {
  if (voucher.validFrom && today < voucher.validFrom) return 'aún no empieza';
  if (voucher.validUntil && today > voucher.validUntil) return 'vencido';
  if (voucher.blockedDates?.includes(today)) return 'hoy no se reciben';
  if (hasLinePromotion) return 'hay productos en promoción';
  const missing = Number(voucher.minPurchase) - subtotal;
  return missing > 0 ? `faltan ${pesos(missing)}` : null;
}

/** What the cashier is told about vouchers for this ticket; null when there is nothing to say. */
export function voucherNotice(promotions, subtotal, context) {
  const vouchers = promotions.filter(isVoucher).sort((a, b) => Number(a.minPurchase) - Number(b.minPurchase));
  if (vouchers.length === 0 || !(subtotal > 0)) return null;
  const usable = vouchers.filter((v) => !voucherBlock(v, subtotal, context));
  if (usable.length > 0) {
    const best = Math.max(...usable.map((v) => Number(v.amount)));
    return { ok: true, message: `Aplica bono de ${pesos(best)}` };
  }
  return { ok: false, message: `No aplica bono: ${voucherBlock(vouchers[0], subtotal, context)}` };
}

/**
 * The promotion the ticket gets: the chosen one while it is still offered, below the subtotal (the server refuses a
 * discount that takes the whole ticket) and, for a voucher, while the ticket qualifies; otherwise none.
 */
export function appliedPromotion(promotions, selectedId, subtotal, context) {
  if (selectedId == null) return null;
  const promotion = promotions.find((p) => p.id === selectedId);
  if (!promotion || !(Number(promotion.amount) < subtotal)) return null;
  return isVoucher(promotion) && voucherBlock(promotion, subtotal, context) ? null : promotion;
}
