import { ITEM_PRODUCT, cartKey, isCombo, isService, productKey, unitsPerLine } from './cartItem';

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

/**
 * Loose units ONE unit of a line takes from each product, as `[productKey, units]` pairs: a product (or pack) takes
 * from its own stock, a combo from the stock of every product inside it, a service from none.
 */
function stockUnits(line) {
  if (isService(line)) return [];
  if (isCombo(line)) {
    return (line.components ?? []).map((c) => [`${ITEM_PRODUCT}-${c.productId}`, c.quantity * (c.unitsPerPresentation ?? 1)]);
  }
  return [[productKey(line), unitsPerLine(line)]];
}

/** Loose units the cart already holds of a product, across every presentation and combo that carries it. */
export function unitsInCart(cart, key) {
  return cart.reduce((sum, line) => sum + stockUnits(line)
    .reduce((units, [k, perLine]) => (k === key ? units + line.quantity * perLine : units), 0), 0);
}

const liveStock = (catalog) => new Map(catalog.map((p) => [productKey(p), stockOf(p)]));

/**
 * Products whose cart lines ask for more units than the catalog currently has. The catalog refreshes on its own, so
 * another seller's sale can lower the stock after an item was added, and a pack, loose units and combos of the same
 * product share one stock. Every line of an affected product is flagged: `{ [cartKey]: { available, requested } }`,
 * in loose units for a product line and in combos for a combo line (how many of that line still fit).
 */
export function stockShortages(cart, catalog) {
  const live = liveStock(catalog);
  const requested = new Map();
  for (const line of cart) {
    for (const [key, units] of stockUnits(line)) requested.set(key, (requested.get(key) ?? 0) + line.quantity * units);
  }
  const result = {};
  for (const line of cart) {
    const short = stockUnits(line).filter(([key]) => requested.get(key) > (live.get(key) ?? 0));
    if (short.length === 0) continue;
    if (isCombo(line)) {
      // What this line may still take of each short product once the other lines took theirs.
      const fit = Math.min(...short.map(([key, units]) =>
        Math.floor(((live.get(key) ?? 0) - (requested.get(key) - line.quantity * units)) / units)));
      result[cartKey(line)] = { available: Math.max(fit, 0), requested: line.quantity };
    } else {
      const [key] = short[0];
      result[cartKey(line)] = { available: live.get(key) ?? 0, requested: requested.get(key) };
    }
  }
  return result;
}

/** How many more of this combo the live stock still fills, after what the cart already holds. */
export function combosAvailable(combo, catalog, cart = []) {
  const live = liveStock(catalog);
  const parts = stockUnits(combo);
  if (parts.length === 0) return 0;
  return Math.max(0, Math.min(...parts.map(([key, units]) => Math.floor(((live.get(key) ?? 0) - unitsInCart(cart, key)) / units))));
}

/** The first product of the combo that does not fill one more combo, with the units left of it, or `null`. */
export function comboShortage(combo, catalog, cart) {
  const live = liveStock(catalog);
  for (const c of combo.components ?? []) {
    const key = `${ITEM_PRODUCT}-${c.productId}`;
    const left = (live.get(key) ?? 0) - unitsInCart(cart, key);
    if (left < c.quantity * (c.unitsPerPresentation ?? 1)) return { name: c.productName, left: Math.max(left, 0) };
  }
  return null;
}
