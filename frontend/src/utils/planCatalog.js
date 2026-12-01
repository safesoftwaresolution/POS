import { formatNumber, money } from './format';

/** Extra document packs of a plan, ordered as the backend sends them; a plan without the field has none. */
export const planExtraPacks = (plan) => (Array.isArray(plan?.extraPacks) ? plan.extraPacks : []);

/**
 * Documents line of a plan: no billing → "Sin facturación"; billing with a number → "300 documentos al año";
 * billing with no number → "Sin definir". Catalog only: nothing here counts or limits documents.
 */
export function planDocumentsLabel(plan) {
  if (plan?.billingIncluded !== true) return 'Sin facturación';
  const documents = plan.includedDocumentsPerYear;
  if (documents === null || documents === undefined) return 'Sin definir';
  return `${formatNumber(documents)} documentos al año`;
}

/** One pack: short "60 docs × $26.000" (back office chips) or long "60 documentos × $26.000". */
export function planPackLabel(pack, { long = false } = {}) {
  return `${formatNumber(pack.documents)} ${long ? 'documentos' : 'docs'} × ${money(pack.price)}`;
}

/** Packs line of the local card: "Paquetes adicionales: 60 documentos × $26.000 · ..." or "Sin paquetes adicionales". */
export function planPacksLabel(plan) {
  const packs = planExtraPacks(plan);
  if (packs.length === 0) return 'Sin paquetes adicionales';
  return `Paquetes adicionales: ${packs.map((p) => planPackLabel(p, { long: true })).join(' · ')}`;
}
