import { cartKey, isService, productKey, unitsPerLine } from './cartItem';

/** Live stock of a catalog entry in loose units; services have no stock limit. */
export const stockOf = (item) => (isService(item) ? Infinity : (item?.quantityAvailable ?? item?.stock ?? 0));

/** Minimum a new product gets when nobody sets one. */
export const DEFAULT_MIN_STOCK = 5;

/**
 * Stock at or below the product's own minimum, 0 included: the same rule as the backend low stock report and alert
 * (`quantity_available <= min_stock`). A service has no stock and is never low.
 */
export const isLowStock = (item) => stockOf(item) <= (item?.minStock ?? 0);

/** Minimum to send to the server: a whole number from 0 up as typed (0 stays 0), or the default when empty or invalid. */
export function parseMinStock(value) {
  const n = Number.parseInt(value, 10);
  return Number.isNaN(n) || n < 0 ? DEFAULT_MIN_STOCK : n;
}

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
