// Presentations of a product (e.g. "Caja x24"): the form state shared by the edit section (saved one by one) and the
// create form (sent together with the new product). The server enforces the rules; these helpers only mirror them so
// the form can warn early.

/** At most this many active presentations per product (RN-PRES-002). */
export const MAX_PRESENTATIONS = 5;

export const EMPTY_PRESENTATION = { name: '', unitsPerPresentation: '', salePrice: '', barcode: '' };

/** The cheapest a presentation may sell for: the cost of its units. */
export function minPresentationPrice(unitPurchasePrice, units) {
  return (Number(unitPurchasePrice) || 0) * (Number(units) || 0);
}

/** Whether the form has the minimum the server asks for: a name, at least 2 units and a price. */
export function canSavePresentation(form) {
  return Boolean(form?.name.trim()) && Number(form.unitsPerPresentation) >= 2 && Number(form.salePrice) > 0;
}

/** The body the API expects for a presentation (`SavePresentationCommand`). */
export function presentationCommand(form) {
  return {
    name: form.name.trim(),
    unitsPerPresentation: Number(form.unitsPerPresentation),
    salePrice: Number(form.salePrice),
    barcode: form.barcode.trim() || null,
    unitMeasureCode: null,
  };
}
