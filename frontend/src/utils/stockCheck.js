import { cartKey, isService } from './cartItem';

/** Live stock of a catalog entry; services have no stock limit. */
export const stockOf = (item) => (isService(item) ? Infinity : (item?.quantityAvailable ?? item?.stock ?? 0));

/**
 * Cart lines asking for more than the catalog currently has. The catalog refreshes on its own, so another
 * seller's sale can lower the stock after an item was added. Returns `{ [cartKey]: { available, requested } }`.
 */
export function stockShortages(cart, catalog) {
  const live = new Map(catalog.map((p) => [cartKey(p), stockOf(p)]));
  const result = {};
  for (const line of cart) {
    if (isService(line)) continue;
    const key = cartKey(line);
    const available = live.has(key) ? live.get(key) : 0;
    if (line.quantity > available) result[key] = { available, requested: line.quantity };
  }
  return result;
}
