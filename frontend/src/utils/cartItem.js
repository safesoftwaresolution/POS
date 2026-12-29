import { linePrice, splitLine } from './productPromotions';

// Una línea del ticket es un producto, un servicio o un combo. Los ids de los tres catálogos son independientes
// (un producto 3 y un servicio 3 pueden convivir), así que la línea se identifica por tipo + id.

export const ITEM_PRODUCT = 'PRODUCT';
export const ITEM_SERVICE = 'SERVICE';
export const ITEM_COMBO = 'COMBO';

export const isService = (item) => item?.itemType === ITEM_SERVICE;

/** A combo sells several products at a fixed price as ONE line; it has no stock of its own. */
export const isCombo = (item) => item?.itemType === ITEM_COMBO;

const kindOf = (item) => {
  if (isCombo(item)) return ITEM_COMBO;
  return isService(item) ? ITEM_SERVICE : ITEM_PRODUCT;
};

/** Identifies the PRODUCT (or service, or combo) of a line, whatever presentation it was sold in. */
export const productKey = (item) => `${kindOf(item)}-${item.id}`;

/** A line is a product or service plus, for products, the presentation sold: a pack and a loose unit are different lines. */
export const cartKey = (item) => (item?.presentationId ? `${productKey(item)}-P${item.presentationId}` : productKey(item));

/** Loose units one unit of this line takes from the stock (1 for a loose unit, 20 for a "Paquete x20"). */
export const unitsPerLine = (item) => item?.unitsPerPresentation ?? 1;

/** Línea del request de venta: exactamente uno de `productId` / `serviceId` / `comboId`. */
export function toSaleLine(item) {
  const kind = kindOf(item);
  return {
    productId: kind === ITEM_PRODUCT ? item.id : null,
    presentationId: kind === ITEM_PRODUCT ? item.presentationId ?? null : null,
    serviceId: kind === ITEM_SERVICE ? item.id : null,
    ...(kind === ITEM_COMBO && { comboId: item.id }),
    // A product promotion travels as its id only: the server checks it and takes the price from it.
    ...(item.promotion && kind === ITEM_PRODUCT && { productPromotionId: item.promotion.id }),
    quantity: item.quantity,
    unitPrice: linePrice(item),
  };
}

/** A cart line as request lines: one, or two when only part of it reaches a promotion's required quantity. */
export const toSaleLines = (item) => splitLine(item).map(toSaleLine);

/** Cart line for a presentation of a catalog product (price, name and factor come from the presentation). */
export function presentationLine(product, presentation) {
  return {
    ...product,
    presentationId: presentation.id,
    presentationName: presentation.name,
    unitsPerPresentation: presentation.unitsPerPresentation,
    price: presentation.salePrice,
    name: `${product.name} — ${presentation.name}`,
  };
}
