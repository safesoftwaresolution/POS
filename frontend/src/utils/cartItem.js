// Una línea del ticket es un producto o un servicio. Los ids de ambos catálogos son independientes
// (un producto 3 y un servicio 3 pueden convivir), así que la línea se identifica por tipo + id.

export const ITEM_PRODUCT = 'PRODUCT';
export const ITEM_SERVICE = 'SERVICE';

export const isService = (item) => item?.itemType === ITEM_SERVICE;

/** Identifies the PRODUCT (or service) of a line, whatever presentation it was sold in. */
export const productKey = (item) => `${isService(item) ? ITEM_SERVICE : ITEM_PRODUCT}-${item.id}`;

/** A line is a product or service plus, for products, the presentation sold: a pack and a loose unit are different lines. */
export const cartKey = (item) => (item?.presentationId ? `${productKey(item)}-P${item.presentationId}` : productKey(item));

/** Loose units one unit of this line takes from the stock (1 for a loose unit, 20 for a "Paquete x20"). */
export const unitsPerLine = (item) => item?.unitsPerPresentation ?? 1;

/** Línea del request de venta: exactamente uno de `productId` / `serviceId`. */
export function toSaleLine(item) {
  return {
    productId: isService(item) ? null : item.id,
    presentationId: item.presentationId ?? null,
    serviceId: isService(item) ? item.id : null,
    quantity: item.quantity,
    unitPrice: item.price,
  };
}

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
