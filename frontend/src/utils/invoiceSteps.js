// La revisión por pasos: primero las líneas (qué entra y cuánto costó) y después los precios de venta.
import { headerProblem, lineProblem, priceProblem, salePriceOf } from './invoiceImport';

const filled = (value) => String(value ?? '').trim() !== '';
const isPrice = (value) => filled(value) && Number.isFinite(Number(value)) && Number(value) >= 0;
const capitalize = (text) => text.charAt(0).toUpperCase() + text.slice(1);

/** Lo que impide dar por lista una línea antes de los precios, o null. */
export function lineIssue(header, row, isShown) {
  const problem = lineProblem(header, row, isShown, { prices: false });
  return problem ? capitalize(problem) : null;
}

/** Por qué una línea está por revisar, o null si está lista. Un aviso de la lectura exige que la persona la marque. */
export function pendingReason(header, row, alerts, isShown) {
  if (row.excluded) return null;
  return lineIssue(header, row, isShown)
    ?? (alerts.length > 0 && !row.reviewed ? 'Revisa el aviso de la lectura y márcala como revisada.' : null);
}

export const pendingCount = (header, rows, alertsFor, isShown) => rows
  .filter((row, index) => pendingReason(header, row, alertsFor(index), isShown) !== null).length;

/** El motivo por el que todavía no se puede pasar a los precios, o null. */
export function itemsProblem(header, rows, alertsFor, isShown) {
  const general = headerProblem(header);
  if (general) return general;
  if (!rows.some((row) => !row.excluded)) return 'No hay líneas para ingresar al inventario.';
  const pending = pendingCount(header, rows, alertsFor, isShown);
  if (pending === 0) return null;
  return pending === 1 ? 'Falta revisar 1 línea para continuar.' : `Falta revisar ${pending} líneas para continuar.`;
}

const lacksPrice = (row) => (row.mode === 'new' && !isPrice(row.newProduct.salePrice));
const badNewPrice = (row) => (row.mode === 'existing' && filled(row.newSalePrice) && !isPrice(row.newSalePrice));

/** El primer motivo por el que los precios no permiten confirmar, o null. */
export function pricesProblem(rows, costs, productOf) {
  const index = rows.findIndex((row) => !row.excluded && (lacksPrice(row) || badNewPrice(row)));
  if (index >= 0) {
    return `Línea ${index + 1}: ${lacksPrice(rows[index]) ? 'escribe el precio de venta.' : 'revisa el precio de venta nuevo.'}`;
  }
  return priceProblem(rows, costs, productOf);
}

/** Cuántos productos nuevos siguen sin precio y cuántas líneas quedarían a pérdida. */
export function priceSummary(rows, costs, productOf) {
  let missing = 0;
  let losing = 0;
  rows.forEach((row, index) => {
    if (row.excluded) return;
    if (lacksPrice(row)) missing += 1;
    const cost = costs?.[index] ?? null;
    const price = salePriceOf(row, rows, productOf(row));
    if (cost !== null && price !== null && price < cost) losing += 1;
  });
  return { missing, losing };
}

const needsCategory = (row) => !row.excluded && row.mode === 'new' && !row.newProduct.categoryId;

export const uncategorizedNewRows = (rows) => rows.filter(needsCategory).length;

/** Pone la categoría a los productos nuevos que no tienen; nunca cambia una ya elegida. */
export const applyCategory = (rows, categoryId) => rows.map((row) => (needsCategory(row)
  ? { ...row, touched: true, newProduct: { ...row.newProduct, categoryId } }
  : row));
