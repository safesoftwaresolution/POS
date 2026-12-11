// What the POS grid shows: every catalog item, plus one item per active presentation of a product ("Caja x12"). A
// presentation is not a product of its own: it points to its product, sells from the same stock (in loose units) and
// gets the same key its cart line will have, so it can be sold without a barcode of its own by tapping it.

import { cartKey, isService } from './cartItem';

const includes = (text, query) => Boolean(text) && text.toLowerCase().includes(query);

function itemMatches(item, query) {
  if (!query) return true;
  return includes(item.name, query) || includes(item.barcode, query) || includes(item.internalCode || item.code, query);
}

/** The product a typed or scanned code points to (product barcode, pack barcode or internal code), if any. */
export function findByCode(products, code) {
  // A service has no barcode: it is found by its code (SRV-…).
  let product = products.find((p) => !isService(p) && p.barcode === code);
  let presentation = null;
  if (!product) {
    // A pack barcode leads to the same product, sold in that presentation.
    product = products.find((p) => p.presentations?.some((pr) => pr.barcode === code));
    presentation = product?.presentations.find((pr) => pr.barcode === code) ?? null;
  }
  product = product || products.find((p) => (p.internalCode || p.code)?.toLowerCase() === code.toLowerCase());
  return product ? { product, presentation } : null;
}

const presentationMatches = (presentation, query) =>
  includes(presentation.name, query) || includes(presentation.barcode, query);

/**
 * Entries `{ key, item, presentation }` for the grid (`presentation` is `null` for the item itself), filtered by the
 * search box and the category chip. A presentation shows when its product matches or when its own name or barcode
 * does; it always comes right after its product.
 */
export function catalogEntries(items, { query = '', category = 'Todos' } = {}) {
  const q = query.trim().toLowerCase();
  const entries = [];
  for (const item of items) {
    if (category !== 'Todos' && item.categoryName !== category) continue;
    const matches = itemMatches(item, q);
    if (matches) entries.push({ key: cartKey(item), item, presentation: null });
    for (const presentation of item.presentations ?? []) {
      if (matches || presentationMatches(presentation, q)) {
        entries.push({ key: cartKey({ ...item, presentationId: presentation.id }), item, presentation });
      }
    }
  }
  return entries;
}
