import { cartKey, isService, productKey, unitsPerLine } from './cartItem';

/** Live stock of a catalog entry in loose units; services have no stock limit. */
export const stockOf = (item) => (isService(item) ? Infinity : (item?.quantityAvailable ?? item?.stock ?? 0));

/** Loose units the cart already holds of a product, across every presentation (a pack counts its units). */
export function unitsInCart(cart, key) {
  return cart.reduce((sum, line) => (productKey(line) === key ? sum + line.quantity * unitsPerLine(line) : sum), 0);
}

/**
 * Products whose cart lines ask for more units than the catalog currently has. The catalog refreshes on its own, so
 * another seller's sale can lower the stock after an item was added, and a pack plus loose units of the same product
 * share one stock. Every line of an affected product is flagged:
 * `{ [cartKey]: { available, requested } }`, both in loose units.
 */
export function stockShortages(cart, catalog) {
  const live = new Map(catalog.map((p) => [productKey(p), stockOf(p)]));
  const requestedByProduct = new Map();
  for (const line of cart) {
    if (isService(line)) continue;
    const key = productKey(line);
    requestedByProduct.set(key, (requestedByProduct.get(key) ?? 0) + line.quantity * unitsPerLine(line));
  }
  const result = {};
  for (const line of cart) {
    if (isService(line)) continue;
    const key = productKey(line);
    const available = live.has(key) ? live.get(key) : 0;
    const requested = requestedByProduct.get(key);
    if (requested > available) result[cartKey(line)] = { available, requested };
  }
  return result;
}

/**
 * How the stock of a product reads in packs: for 55 loose units and a "Paquete x20" → `{ packs: 2, loose: 15, name }`.
 * Uses the biggest presentation; `null` when the product has none or the stock does not fill even one.
 */
export function describeStock(stock, presentations = []) {
  const biggest = presentations.reduce((max, p) => (!max || p.unitsPerPresentation > max.unitsPerPresentation ? p : max), null);
  if (!biggest || stock < biggest.unitsPerPresentation) return null;
  return {
    packs: Math.floor(stock / biggest.unitsPerPresentation),
    loose: stock % biggest.unitsPerPresentation,
    name: biggest.name,
  };
}
