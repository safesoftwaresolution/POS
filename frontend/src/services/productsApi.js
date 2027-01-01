import { fetchApi } from './http';
import { parseMinStock } from '../utils/stockCheck';

export async function getProductsApi(search = '', categoryId = null, page = 0, size = 50, active = true) {
  const params = new URLSearchParams({ page, size });
  if (search) params.append('search', search);
  if (categoryId) params.append('categoryId', categoryId);
  if (active !== null) params.append('active', active);

  const data = await fetchApi(`/products?${params.toString()}`);
  return data.content || data || [];
}

/**
 * Trae TODO el catálogo recorriendo las páginas del backend. `getProductsApi()` solo devuelve la primera página
 * (50 ítems): para filtrar en memoria, escanear códigos o sumar métricas hay que usar esta.
 */
export async function getAllProductsApi(active = true, pageSize = 200) {
  const all = [];
  for (let page = 0; ; page += 1) {
    const params = new URLSearchParams({ page, size: pageSize });
    if (active !== null) params.append('active', active);
    const data = await fetchApi(`/products?${params.toString()}`);
    const items = data.content || data || [];
    all.push(...items);
    if (data.last !== false || items.length === 0) break;
  }
  return all;
}

/**
 * Catálogo activo para pantallas que solo dibujan, buscan o cuentan (POS, alerta de stock bajo): una sola petición
 * liviana, sin paginar y sin costos ni descripciones. Para editar productos use `getAllProductsApi`.
 */
export async function getPosCatalogApi() {
  return await fetchApi('/products/pos');
}

/** Pins (or unpins) a product at the top of the signed-in user's POS. */
export async function setProductPinApi(id, pinned) {
  return await fetchApi(`/products/${id}/pin`, { method: pinned ? 'PUT' : 'DELETE' });
}

export async function getProductApi(id) {
  return await fetchApi(`/products/${id}`);
}

export async function createProductApi(productData) {
  return await fetchApi('/products', {
    method: 'POST',
    body: JSON.stringify({
      name: productData.name,
      description: productData.description || productData.name,
      internalCode: productData.internalCode,
      barcode: productData.barcode,
      categoryId: productData.categoryId,
      subcategoryId: productData.subcategoryId || null,
      purchasePrice: parseFloat(productData.purchasePrice),
      salePrice: parseFloat(productData.price || productData.salePrice),
      minStock: parseMinStock(productData.minStock),
      imageUrl: productData.imageUrl || null,
      presentations: productData.presentations || [],
    }),
  });
}

export async function updateProductApi(id, productData) {
  return await fetchApi(`/products/${id}`, {
    method: 'PUT',
    body: JSON.stringify(productData),
  });
}

// Cambia solo el umbral de reabastecimiento (no mueve stock). Devuelve el producto actualizado.
export async function updateMinStockApi(id, minStock) {
  return await fetchApi(`/products/${id}/min-stock`, {
    method: 'PATCH',
    body: JSON.stringify({ minStock }),
  });
}

// Marca (o desmarca) el producto para ver en Ventas cuánto ha generado. Devuelve el producto actualizado.
export async function setRevenueTrackingApi(id, tracked) {
  return await fetchApi(`/products/${id}/revenue-tracking`, {
    method: 'PATCH',
    body: JSON.stringify({ tracked }),
  });
}

/** Da un código de barras interno a cada producto del local que no tiene uno. Devuelve { generated }. */
export async function generateMissingBarcodesApi() {
  return await fetchApi('/products/barcodes/generate', { method: 'POST' });
}

export async function deleteProductApi(id) {
  return await fetchApi(`/products/${id}`, { method: 'DELETE' });
}

// Lotes de vencimiento de un producto: { lots: [{ id, lotCode, quantity, remainingQuantity, expirationDate }], undatedQuantity }.
export async function getProductLotsApi(productId) {
  return await fetchApi(`/products/${productId}/lots`);
}

// Le pone fecha a unidades que ya estaban en el inventario sin ella (no mueve stock).
export async function addProductLotApi(productId, { quantity, expirationDate, lotCode }) {
  return await fetchApi(`/products/${productId}/lots`, {
    method: 'POST',
    body: JSON.stringify({ quantity, expirationDate, lotCode: lotCode || null }),
  });
}

// Corrige la fecha, el código y (si se envía `quantity`) las unidades que le quedan al lote. No toca el stock del producto.
export async function updateProductLotApi(productId, lotId, { expirationDate, lotCode, quantity }) {
  return await fetchApi(`/products/${productId}/lots/${lotId}`, {
    method: 'PUT',
    body: JSON.stringify({ expirationDate, lotCode: lotCode || null, quantity: quantity ?? null }),
  });
}

export async function deleteProductLotApi(productId, lotId) {
  return await fetchApi(`/products/${productId}/lots/${lotId}`, { method: 'DELETE' });
}

// Presentaciones de un producto (paquetes): { id, name, unitsPerPresentation, salePrice, barcode, unitMeasureCode, active }.
// El stock sigue contándose en unidades sueltas; la presentación solo trae su factor, su precio y su código.
export async function getProductPresentationsApi(productId) {
  return await fetchApi(`/products/${productId}/presentations`);
}

export async function createProductPresentationApi(productId, command) {
  return await fetchApi(`/products/${productId}/presentations`, { method: 'POST', body: JSON.stringify(command) });
}

export async function updateProductPresentationApi(productId, presentationId, command) {
  return await fetchApi(`/products/${productId}/presentations/${presentationId}`, { method: 'PUT', body: JSON.stringify(command) });
}

export async function changeProductPresentationStatusApi(productId, presentationId, active) {
  return await fetchApi(`/products/${productId}/presentations/${presentationId}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ active }),
  });
}

export async function changeProductStatusApi(id, active) {
  return await fetchApi(`/products/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ active }),
  });
}

/** Borra de R2 una foto recién subida que no llegó a guardarse en ningún producto. */
export async function deleteStorageFileApi(key) {
  return fetchApi(`/storage/files?key=${encodeURIComponent(key)}`, { method: 'DELETE' });
}

// Borra TODOS los productos del local activo con su inventario e historial. Solo ADMINISTRATOR.
export async function resetCatalogApi(confirmName) {
  return await fetchApi('/stores/me/reset-catalog', { method: 'POST', body: JSON.stringify({ confirmName }) });
}
