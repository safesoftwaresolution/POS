// Product promotions: a fixed price for a product or one of its presentations, valid for some days. A ticket line keeps its
// normal `price` and, when the cashier picks a promotion, a `promotion: { id, name, price, required? }` (`price` is per
// unit); what the line costs is `lineTotal`. A promotion may require N equal units: only complete groups of N get its
// price and the rest of the line stays at the normal one. The server checks it again and takes the price from it.

const num = (value) => Number(value) || 0;

/** Equal units an offer needs for its price. */
export const requiredOf = (offer) => Number(offer?.requiredQuantity) || 1;

/** Units of the line that take its chosen promotion: all of them, or only the complete groups. */
export function promotedQuantity(line) {
  if (!line?.promotion) return 0;
  const quantity = line.quantity ?? 1;
  return quantity - (quantity % (line.promotion.required || 1));
}

/** What one unit (or pack) of the line is charged: the promo price only while every unit takes it. */
export const linePrice = (line) => (line?.promotion && promotedQuantity(line) === (line.quantity ?? 1)
  ? num(line.promotion.price) : num(line?.price));

/** What the whole line costs. */
export function lineTotal(line) {
  const promoted = promotedQuantity(line);
  return promoted * num(line?.promotion?.price) + (num(line?.quantity) - promoted) * num(line?.price);
}

/** The line as it is sold: the units in the promotion and, when some are left over, those at the normal price. */
export function splitLine(line) {
  const promoted = promotedQuantity(line);
  if (!line.promotion || promoted === line.quantity) return [line];
  const rest = { ...chooseOffer(line, null), quantity: line.quantity - promoted };
  return promoted ? [{ ...line, quantity: promoted }, rest] : [rest];
}

/** Product promotions the cashier can choose for a line: same product and same presentation (none = the loose unit). */
export function offersFor(offers, line) {
  if (!line || line.itemType === 'SERVICE' || line.itemType === 'COMBO' || !offers?.length) return [];
  return offers.filter((o) => o.productId === line.id && (o.presentationId ?? null) === (line.presentationId ?? null));
}

/** The line with this offer chosen, or back to the normal price when `offer` is null. */
export function chooseOffer(line, offer) {
  if (!offer) {
    const { promotion: _dropped, ...rest } = line;
    return rest;
  }
  const required = requiredOf(offer);
  return {
    ...line,
    promotion: { id: offer.id, name: offer.name, price: num(offer.promoPrice) / required, ...(required > 1 && { required }) },
  };
}

/**
 * Keeps the chosen promotions in step with what the server offers today: one that ended (or was deleted, or moved to
 * another item) goes back to the normal price, and one whose price changed takes the new price. Lines without a
 * promotion come out untouched.
 */
export function syncLinePromotions(lines, offers) {
  return lines.map((line) => {
    if (!line.promotion) return line;
    const offer = offersFor(offers, line).find((o) => o.id === line.promotion.id);
    if (!offer) return chooseOffer(line, null);
    const required = requiredOf(offer);
    return num(offer.promoPrice) / required === num(line.promotion.price) && required === (line.promotion.required || 1)
      && offer.name === line.promotion.name
      ? line
      : chooseOffer(line, offer);
  });
}

/** Days left of an offer counting today (the last day still counts); 0 when it already ended. */
export function daysLeft(offer, today = new Date()) {
  const [y, m, d] = String(offer?.endsOn || '').split('-').map(Number);
  if (!y || !m || !d) return 0;
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  const end = new Date(y, m - 1, d);
  return Math.max(0, Math.round((end - start) / 86400000) + 1);
}

// ---- Management form (ADMINISTRATOR): rules mirrored from the server to warn before saving. ----

export const MAX_NAME_LENGTH = 60;
export const MAX_DURATION_DAYS = 366;
export const MAX_REQUIRED_QUANTITY = 1000;

/** Local date as yyyy-MM-dd (not UTC: at night in Colombia UTC is already tomorrow). */
export function todayIso(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export const emptyProductPromotion = () => ({
  id: null, name: '', productId: '', presentationId: '', promoPrice: '', requiredQuantity: '1', startsOn: todayIso(), durationDays: '7',
});

/** Form state to edit a saved promotion without losing its cents. */
export function productPromotionForm(promotion) {
  if (!promotion) return emptyProductPromotion();
  return {
    id: promotion.id,
    name: promotion.name,
    productId: String(promotion.productId),
    presentationId: promotion.presentationId == null ? '' : String(promotion.presentationId),
    promoPrice: String(promotion.promoPrice ?? ''),
    requiredQuantity: String(requiredOf(promotion)),
    startsOn: promotion.startsOn,
    durationDays: String(promotion.durationDays),
  };
}

/** Last day (yyyy-MM-dd, still included) of a promotion, or null while the first day or the duration is not usable. */
export function lastDayOf(startsOn, durationDays) {
  const [y, m, d] = String(startsOn || '').split('-').map(Number);
  const days = Number(durationDays);
  if (!y || !m || !d || !Number.isInteger(days) || days < 1 || days > MAX_DURATION_DAYS) return null;
  return todayIso(new Date(y, m - 1, d + days - 1));
}

/** Days a promotion lasts from its first to its last day, both included; null outside the allowed duration. */
export function durationUntil(startsOn, endsOn) {
  const [from, to] = [startsOn, endsOn].map((iso) => Date.parse(`${iso}T00:00:00Z`));
  const days = Math.round((to - from) / 86400000) + 1;
  return days >= 1 && days <= MAX_DURATION_DAYS ? days : null;
}

const sameName = (a, b) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** First thing to fix before saving, or null. `promotions` are the store's saved ones. */
export function productPromotionProblem(form, promotions = []) {
  const name = form.name.trim();
  if (!name) return 'Indica el nombre de la promoción.';
  if (name.length > MAX_NAME_LENGTH) return `El nombre admite máximo ${MAX_NAME_LENGTH} caracteres.`;
  if (promotions.some((p) => p.id !== form.id && sameName(p.name, name))) return 'Ya existe una promoción con ese nombre.';
  if (!form.productId) return 'Elige el producto de la promoción.';
  if (!(Number(form.promoPrice) > 0)) return 'Indica el precio promocional (mayor que cero).';
  if (!/^\d+(?:\.\d{1,2})?$/.test(String(form.promoPrice))) return 'El precio admite máximo dos decimales.';
  const required = Number(form.requiredQuantity ?? 1);
  if (!Number.isInteger(required) || required < 1 || required > MAX_REQUIRED_QUANTITY) {
    return `La cantidad requerida va de 1 a ${MAX_REQUIRED_QUANTITY}.`;
  }
  if (Math.round(Number(form.promoPrice) * 100) % required !== 0) {
    return `El precio del grupo debe dividirse exacto entre ${required} unidades.`;
  }
  if (!form.startsOn) return 'Indica desde qué día arranca.';
  const days = Number(form.durationDays);
  if (!Number.isInteger(days) || days < 1 || days > MAX_DURATION_DAYS) {
    return `La promoción dura entre 1 y ${MAX_DURATION_DAYS} días.`;
  }
  return null;
}

/** Body for POST/PUT /promotions/products. */
export function productPromotionCommand(form) {
  return {
    name: form.name.trim(),
    productId: Number(form.productId),
    presentationId: form.presentationId === '' ? null : Number(form.presentationId),
    promoPrice: Number(form.promoPrice),
    requiredQuantity: Number(form.requiredQuantity || 1),
    startsOn: form.startsOn,
    durationDays: Number(form.durationDays),
  };
}

/** 'upcoming' before its first day, 'active' from the first to the last day, 'ended' after it. */
export function promotionStatus(promotion, today = new Date()) {
  const day = todayIso(today);
  if (day < promotion.startsOn) return 'upcoming';
  return day > promotion.endsOn ? 'ended' : 'active';
}
