/** The lines of an items correction, from a sale (`productName`) or a review request (`name`). */
export const toLines = (items = []) => items.map((i) => ({
  productId: i.productId ?? null,
  presentationId: i.presentationId ?? null,
  serviceId: i.serviceId ?? null,
  comboId: i.comboId ?? null,
  productPromotionId: i.productPromotionId ?? null,
  name: i.name ?? i.productName,
  quantity: i.quantity,
  unitPrice: i.unitPrice,
  soldByWeight: Boolean(i.soldByWeight),
}));

export const lineKey = (l) => [l.productId, l.presentationId, l.serviceId, l.comboId, l.productPromotionId].join('/');

/** Only what the server reads: names and prices are its own. */
export const toItemCommands = (lines) => lines.map((l) => ({
  productId: l.productId,
  presentationId: l.presentationId,
  serviceId: l.serviceId,
  comboId: l.comboId,
  productPromotionId: l.productPromotionId,
  quantity: Number(l.quantity),
}));

export const validLines = (lines) => lines.length > 0
  && lines.every((l) => Number.isInteger(Number(l.quantity)) && Number(l.quantity) > 0);

/** Weighed lines count grams at a price per kilo, rounded to whole pesos as the server does. */
export const linesTotal = (lines) => lines.reduce((sum, l) => sum + (l.soldByWeight
  ? Math.round((l.unitPrice * l.quantity) / 1000)
  : l.unitPrice * l.quantity), 0);

/** Adds a catalog entry; one already on the list gets one more (100 g when sold by weight). */
export const addLine = (lines, entry) => {
  const step = entry.soldByWeight ? 100 : 1;
  const key = lineKey(entry);
  return lines.some((l) => lineKey(l) === key)
    ? lines.map((l) => (lineKey(l) === key ? { ...l, quantity: Number(l.quantity) + step } : l))
    : [...lines, { ...entry, quantity: step }];
};

/** Every product and pack of the POS catalog as a line to add. */
export const catalogEntries = (products) => products.flatMap((p) => [
  { id: null, name: p.name, unitPrice: p.salePrice, soldByWeight: p.soldByWeight },
  ...(p.presentations || []).filter((x) => x.active !== false)
    .map((x) => ({ id: x.id, name: `${p.name} — ${x.name}`, unitPrice: x.salePrice, soldByWeight: false })),
].map((e) => ({
  productId: p.id,
  presentationId: e.id,
  serviceId: null,
  comboId: null,
  productPromotionId: null,
  name: e.name,
  unitPrice: e.unitPrice,
  soldByWeight: Boolean(e.soldByWeight),
})));
