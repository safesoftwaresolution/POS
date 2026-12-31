// What the POS grid shows: every catalog item, plus one item per active presentation of a product ("Caja x12"). A
// presentation is not a product of its own: it points to its product, sells from the same stock (in loose units) and
// gets the same key its cart line will have, so it can be sold without a barcode of its own by tapping it.

import { ITEM_COMBO, cartKey, isCombo, isService } from './cartItem';
import { combosAvailable } from './stockCheck';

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
 * does; it always comes right after its product. What the user pinned goes first; the rest keeps its order.
 */
export function catalogEntries(items, { query = '', category = 'Todos' } = {}) {
  const q = query.trim().toLowerCase();
  const entries = [];
  const pinnedFirst = [...items].sort((a, b) => Boolean(b.pinned) - Boolean(a.pinned));
  for (const item of pinnedFirst) {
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

/** Chip of the POS grid where the store's combos are listed. */
export const COMBOS_CATEGORY = 'Combos';

/** A combo of `GET /combos/pos` as a POS catalog item: its own kind (its id may repeat a product's) and chip. */
export const comboCatalogItem = (combo) => ({ ...combo, itemType: ITEM_COMBO, categoryName: COMBOS_CATEGORY });

/**
 * The catalog with each combo's `quantityAvailable` set to how many combos the live stock of its products fills, so its
 * card shows "Agotado" like a product. Products and services keep their own object.
 */
export function withComboStock(items) {
  return items.map((item) => (isCombo(item) ? { ...item, quantityAvailable: combosAvailable(item, items) } : item));
}
