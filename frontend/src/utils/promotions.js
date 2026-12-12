// Fixed-amount promotions: form state and the rules the server enforces (mirrored to warn before saving).

export const MAX_NAME_LENGTH = 60;

export const EMPTY_PROMOTION = { id: null, name: '', amount: '' };

/** Form state for a new promotion, or for editing a saved amount without losing cents. */
export function promotionForm(promotion) {
  if (!promotion) return { ...EMPTY_PROMOTION };
  return { id: promotion.id, name: promotion.name, amount: String(promotion.amount ?? '') };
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
  return null;
}

/** Body for POST/PUT /promotions. */
export function promotionCommand(form) {
  return { name: form.name.trim(), amount: Number(form.amount) };
}

/**
 * The promotion the ticket gets: the chosen one while it is still offered and below the subtotal (the server refuses a
 * discount that takes the whole ticket), otherwise none.
 */
export function appliedPromotion(promotions, selectedId, subtotal) {
  if (selectedId == null) return null;
  const promotion = promotions.find((p) => p.id === selectedId);
  return promotion && Number(promotion.amount) < subtotal ? promotion : null;
}
