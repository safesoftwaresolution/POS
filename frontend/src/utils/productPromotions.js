// Product promotions: a fixed price for a product or one of its presentations, valid for some days. A ticket line keeps its
// normal `price` and, when the cashier picks a promotion, a `promotion: { id, name, price }`; what the line costs is
// `linePrice`. The server checks the promotion again and takes the price from it.

const num = (value) => Number(value) || 0;

/** What one unit (or pack) of the line is charged: the promo price while a promotion is chosen, else its price. */
export const linePrice = (line) => (line?.promotion ? num(line.promotion.price) : num(line?.price));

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
  return { ...line, promotion: { id: offer.id, name: offer.name, price: num(offer.promoPrice) } };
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
    return num(offer.promoPrice) === num(line.promotion.price) && offer.name === line.promotion.name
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

/** Local date as yyyy-MM-dd (not UTC: at night in Colombia UTC is already tomorrow). */
export function todayIso(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export const emptyProductPromotion = () => ({
  id: null, name: '', productId: '', presentationId: '', promoPrice: '', startsOn: todayIso(), durationDays: '7',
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
    startsOn: promotion.startsOn,
    durationDays: String(promotion.durationDays),
  };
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
