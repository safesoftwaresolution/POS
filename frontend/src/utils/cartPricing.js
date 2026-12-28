// A ticket keeps the price each line was added with; the server charges today's. This brings the lines up to date so
// the cashier sees what will actually be charged.

import { productKey } from './cartItem';
import { linePrice } from './productPromotions';

function currentPrice(line, product) {
  if (line.presentationId) {
    return product.presentations?.find((p) => p.id === line.presentationId)?.salePrice;
  }
  return product.salePrice ?? product.price;
}

/** Lines with the live catalog price; a line whose price moved also carries `previousPrice`. */
export function repriceCart(lines, products) {
  const byKey = new Map(products.map((product) => [productKey(product), product]));
  return lines.map((line) => {
    const product = byKey.get(productKey(line));
    const price = product ? currentPrice(line, product) : undefined;
    return price === undefined || price === null || price === line.price
      ? line
      : { ...line, price, previousPrice: line.price };
  });
}

/** Total of the ticket in pesos, free of floating point residue (the server compares it to the cent). */
export const ticketTotal = (cart) => Math.round(cart.reduce((sum, item) => sum + linePrice(item) * item.quantity, 0) * 100) / 100;
