// Planes que muestra la landing (Pricing.astro) y que resume la pregunta de precios (faq.js).
// Es una copia del catalogo de backend/src/main/resources/db/migration/V51__Plan_Catalog.sql (los usuarios adicionales
// de los tres primeros planes vienen de V22__Store_Plans.sql): si los precios, usuarios, documentos o paquetes cambian
// en el back office, hay que actualizarlos aqui y volver a desplegar la landing.
// Los precios anuales son los de la oferta comercial y equivalen a diez mensualidades.
export const TRIAL_DAYS = 8;

const extraPacks = [
  { documents: '60', price: '$26.000' },
  { documents: '140', price: '$60.000' },
];

// documentsPerYear null = el plan no incluye facturacion electronica.
export const plans = [
  { name: 'Emprendedor', price: '$39.900', yearlyPrice: '$399.000', additionalUsers: 1, documentsPerYear: null, packs: [] },
  { name: 'Negocio', price: '$59.900', yearlyPrice: '$599.000', additionalUsers: 4, documentsPerYear: '300', packs: extraPacks },
  { name: 'Profesional', price: '$89.900', yearlyPrice: '$899.000', additionalUsers: 10, documentsPerYear: '1.500', packs: extraPacks },
  { name: 'Empresa', price: '$129.900', yearlyPrice: '$1.299.000', additionalUsers: 20, documentsPerYear: '5.000', packs: [] },
];
