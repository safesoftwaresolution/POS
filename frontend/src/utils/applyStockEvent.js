import { ITEM_PRODUCT } from './cartItem';

/**
 * Applies a stock event ({ productId, quantityAvailable }) to the POS catalog. Returns the same array when the
 * product is not in it or already has that stock, so React skips the render; otherwise only that item changes.
 */
export default function applyStockEvent(catalog, event) {
  const index = catalog.findIndex((p) => p.itemType === ITEM_PRODUCT && p.id === event.productId);
  if (index === -1 || catalog[index].quantityAvailable === event.quantityAvailable) return catalog;
  const next = catalog.slice();
  next[index] = { ...catalog[index], quantityAvailable: event.quantityAvailable };
  return next;
}
