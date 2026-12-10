// Presentations of a product (e.g. "Caja x24"): the form state shared by the edit section (saved one by one) and the
// create form (sent together with the new product). The server enforces the rules; these helpers only mirror them so
// the form can warn early.

import { money } from './format';

/** At most this many active presentations per product (RN-PRES-002). */
export const MAX_PRESENTATIONS = 5;

export const EMPTY_PRESENTATION = { name: '', unitsPerPresentation: '', salePrice: '', barcode: '' };

/** The cheapest a presentation may sell for: the cost of its units. */
export function minPresentationPrice(unitPurchasePrice, units) {
  return (Number(unitPurchasePrice) || 0) * (Number(units) || 0);
}

/**
 * What still keeps the form from being saved, in words for the user, or `null` when it can be saved: a name, at least
 * 2 units, a price, and (when the unit cost is known) a price not under the cost of its units, as the server checks.
 */
export function presentationProblem(form, unitPurchasePrice = 0) {
  if (!form?.name?.trim()) return 'Escribe el nombre del paquete, por ejemplo "Caja x12".';
  const units = Number(form.unitsPerPresentation);
  if (!units) return 'Indica cuántas unidades trae el paquete.';
  if (units < 2) return 'Un paquete trae 2 unidades o más: 1 unidad ya es el producto.';
  const price = Number(form.salePrice);
  if (!(price > 0)) return 'Indica el precio de venta del paquete.';
  const minPrice = minPresentationPrice(unitPurchasePrice, units);
  if (price < minPrice) return `El precio no puede ser menor que el costo de ${units} unidades (${money(minPrice)}).`;
  return null;
}

/** Whether the form has everything the server asks for (see `presentationProblem`). */
export function canSavePresentation(form, unitPurchasePrice = 0) {
  return presentationProblem(form, unitPurchasePrice) === null;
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
