import { expect, it } from 'vitest';
import { formatNumber } from './format';
import { planDocumentsLabel, planExtraPacks, planPackLabel, planPacksLabel } from './planCatalog';

it('says "Sin facturación" when billing is not included, whatever the document count', () => {
  expect(planDocumentsLabel({ billingIncluded: false, includedDocumentsPerYear: null })).toBe('Sin facturación');
  expect(planDocumentsLabel({ billingIncluded: false, includedDocumentsPerYear: 300 })).toBe('Sin facturación');
});

it('says how many documents per year when billing is included and the number is defined', () => {
  expect(planDocumentsLabel({ billingIncluded: true, includedDocumentsPerYear: 300 })).toBe('300 documentos al año');
  expect(planDocumentsLabel({ billingIncluded: true, includedDocumentsPerYear: 5000 }))
    .toBe(`${formatNumber(5000)} documentos al año`);
  expect(planDocumentsLabel({ billingIncluded: true, includedDocumentsPerYear: 0 })).toBe('0 documentos al año');
});

it('says "Sin definir" when billing is included but the number is null', () => {
  expect(planDocumentsLabel({ billingIncluded: true, includedDocumentsPerYear: null })).toBe('Sin definir');
});

it('tolerates a plan without the catalog fields (billing off, no documents, no packs)', () => {
  const legacy = { code: 'BASIC', name: 'Básico' };
  expect(planDocumentsLabel(legacy)).toBe('Sin facturación');
  expect(planExtraPacks(legacy)).toEqual([]);
  expect(planExtraPacks({ extraPacks: null })).toEqual([]);
  expect(planDocumentsLabel({ billingIncluded: true })).toBe('Sin definir');
});

it('labels a pack in the short and in the long form', () => {
  expect(planPackLabel({ documents: 60, price: 26000 })).toBe('60 docs × $26.000');
  expect(planPackLabel({ documents: 140, price: 60000 }, { long: true })).toBe('140 documentos × $60.000');
});

it('joins the packs for the local card and says "Sin paquetes adicionales" when there are none', () => {
  const packs = [{ documents: 60, price: 26000 }, { documents: 140, price: 60000 }];
  expect(planPacksLabel({ extraPacks: packs })).toBe('Paquetes adicionales: 60 documentos × $26.000 · 140 documentos × $60.000');
  expect(planPacksLabel({ extraPacks: [] })).toBe('Sin paquetes adicionales');
  expect(planPacksLabel({})).toBe('Sin paquetes adicionales');
});
