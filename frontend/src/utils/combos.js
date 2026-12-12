// Combos of the store (backend/docs/modules/combos/spec.md): a fixed price for several products or packs sold together
// as ONE ticket line. The form state lives here so the page stays a thin container; the server enforces every rule,
// these helpers only mirror them to warn early.

/** At most this many components per combo (RN-COMBO-002). */
export const MAX_COMPONENTS = 20;

const MAX_QUANTITY = 1000;
const MAX_NAME = 100;

/** VAT rates a combo may charge; an empty choice lets the server use the highest rate of its products. */
export const COMBO_TAX_RATES = ['0', '5', '19'];

export const EMPTY_COMBO = { id: null, name: '', salePrice: '', taxRate: '', components: [] };

const sameComponent = (a, b) => a.productId === b.productId && (a.presentationId ?? null) === (b.presentationId ?? null);

/** Adds a product (or one of its packs) to the combo; adding it again raises its quantity instead of repeating it. */
export function addComponent(form, product, presentation = null) {
  const added = { productId: product.id, presentationId: presentation?.id ?? null, quantity: '1' };
  const index = form.components.findIndex((component) => sameComponent(component, added));
  if (index === -1) return { ...form, components: [...form.components, added] };
  return setComponentQuantity(form, index, String((Number(form.components[index].quantity) || 0) + 1));
}

export function setComponentQuantity(form, index, quantity) {
  return { ...form, components: form.components.map((c, i) => (i === index ? { ...c, quantity } : c)) };
}

export function removeComponent(form, index) {
  return { ...form, components: form.components.filter((_, i) => i !== index) };
}

/** Today's price of ONE unit of the component (its pack price for a pack), or `null` when the catalog lacks it. */
export function componentPrice(component, catalog) {
  const product = catalog.find((p) => p.id === component.productId);
  if (!product) return null;
  if (!component.presentationId) return Number(product.salePrice ?? product.price ?? 0);
  const presentation = product.presentations?.find((p) => p.id === component.presentationId);
  return presentation ? Number(presentation.salePrice) : null;
}

/**
 * Name of a component ("Galletas — Six pack"): from the catalog, or from the saved combo when its product or pack is
 * no longer in the active catalog (it was deactivated after the combo was made).
 */
export function componentLabel(component, catalog, saved = []) {
  const product = catalog.find((p) => p.id === component.productId);
  const presentation = component.presentationId
    ? product?.presentations?.find((p) => p.id === component.presentationId)
    : null;
  const known = saved.find((c) => sameComponent(c, component));
  const productName = product?.name ?? known?.productName ?? `Producto ${component.productId}`;
  if (!component.presentationId) return productName;
  return `${productName} — ${presentation?.name ?? known?.presentationName ?? 'Paquete'}`;
}

/** What the components cost bought one by one today: the reference the combo price is compared with. */
export function regularPrice(components, catalog) {
  return components.reduce((sum, c) => sum + (componentPrice(c, catalog) ?? 0) * (Number(c.quantity) || 0), 0);
}

/** The value the form suggests for the combo: what its products cost one by one, in whole pesos. */
export function suggestedPrice(components, catalog) {
  return Math.round(regularPrice(components, catalog));
}

/** The administrator accepts the suggested value as the combo value. */
export function applySuggestedPrice(form, catalog) {
  return { ...form, salePrice: String(suggestedPrice(form.components, catalog)) };
}

const validQuantity = (value) => {
  const n = Number(value);
  return Number.isInteger(n) && n >= 1 && n <= MAX_QUANTITY;
};

/**
 * What still keeps the combo from being saved, in words for the user, or `null` when it can be saved. Checked in the
 * order of the form: name, products, then the combo value.
 */
export function comboProblem(form) {
  const name = form?.name?.trim();
  if (!name) return 'Escribe el nombre del combo.';
  if (name.length > MAX_NAME) return `El nombre del combo admite hasta ${MAX_NAME} caracteres.`;
  if (form.components.length === 0) return 'Agrega al menos un producto al combo.';
  if (form.components.length > MAX_COMPONENTS) return `Un combo lleva hasta ${MAX_COMPONENTS} productos.`;
  if (!form.components.every((c) => validQuantity(c.quantity))) return `Cada producto del combo va de 1 a ${MAX_QUANTITY} unidades.`;
  if (!(Number(form.salePrice) > 0)) return 'Indica el valor del combo.';
  return null;
}

/** The body the API expects (`SaveComboCommand`). */
export function comboCommand(form) {
  return {
    name: form.name.trim(),
    salePrice: Number(form.salePrice),
    taxRate: form.taxRate === '' ? null : Number(form.taxRate),
    components: form.components.map((c) => ({
      productId: c.productId,
      presentationId: c.presentationId ?? null,
      quantity: Number(c.quantity),
    })),
  };
}

/** A saved combo (`ComboDto`) as form state. */
export function comboForm(combo) {
  return {
    id: combo.id,
    name: combo.name ?? '',
    salePrice: combo.salePrice != null ? String(Math.round(combo.salePrice)) : '',
    taxRate: String(Number(combo.taxRate ?? 0)),
    components: (combo.components ?? []).map((c) => ({
      productId: c.productId,
      presentationId: c.presentationId ?? null,
      quantity: String(c.quantity),
    })),
  };
}
