import { fetchApi, newIdempotencyKey } from './http';

export async function getSalesApi(page = 0, size = 20) {
  const data = await fetchApi(`/sales?page=${page}&size=${size}`);
  return data.content || data || [];
}

/**
 * Búsqueda paginada de ventas del local. `dateFrom`/`dateTo` son ISO con hora (`2026-10-24T00:00:00`).
 * Devuelve la página completa de Spring: `{ content, totalElements, totalPages, number }`.
 */
export async function searchSalesApi({ dateFrom, dateTo, customerId, page = 0, size = 20 } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (dateFrom) params.set('dateFrom', dateFrom);
  if (dateTo) params.set('dateTo', dateTo);
  if (customerId) params.set('customerId', String(customerId));
  const data = await fetchApi(`/sales?${params.toString()}`);
  return Array.isArray(data)
    ? { content: data, totalElements: data.length, totalPages: 1, number: 0 }
    : data;
}

export async function getSaleByIdApi(id) {
  return await fetchApi(`/sales/${id}`);
}

export async function getSaleReturnsApi(saleId) {
  return await fetchApi(`/sales/${saleId}/returns`);
}

export async function createSaleReturnApi(saleId, reason, items) {
  return await fetchApi(`/sales/${saleId}/returns`, {
    method: 'POST',
    body: JSON.stringify({
      reason: reason || null,
      items: items.map((item) => ({
        saleItemId: item.saleItemId,
        quantity: item.quantity,
      })),
    }),
  });
}

export async function requestSaleCorrectionApi(saleId, request) {
  return await fetchApi(`/sales/${saleId}/corrections`, { method: 'POST', body: JSON.stringify(request) });
}

export async function getSaleCorrectionsApi({ status, page = 0, size = 20 } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (status) params.set('status', status);
  return await fetchApi(`/sales/corrections?${params.toString()}`);
}

export async function approveSaleCorrectionApi(id, review) {
  return await fetchApi(`/sales/corrections/${id}/approve`, { method: 'POST', body: JSON.stringify(review) });
}

export async function rejectSaleCorrectionApi(id, review) {
  return await fetchApi(`/sales/corrections/${id}/reject`, { method: 'POST', body: JSON.stringify(review) });
}

export async function createSaleApi(saleCommand, idempotencyKey) {
  // La Idempotency-Key evita ventas duplicadas si el request se reintenta (doble clic,
  // reintento de red o renovación 401). El mismo valor se reenvía en cada reintento.
  const key = idempotencyKey || newIdempotencyKey();
  return await fetchApi('/sales', {
    method: 'POST',
    headers: { 'Idempotency-Key': key },
    body: JSON.stringify({
      customerId: saleCommand.customerId || null,
      items: saleCommand.items.map(item => ({
        productId: item.productId ?? null,
        // Without it the server sells one loose unit at the unit price instead of the pack.
        presentationId: item.presentationId ?? null,
        serviceId: item.serviceId ?? null,
        // A combo line carries only its id (the server reads its products, price and VAT); other lines stay as they were.
        ...(item.comboId != null && { comboId: item.comboId }),
        // A product promotion travels as its id only: the server checks the days and takes the price from it.
        ...(item.productPromotionId != null && { productPromotionId: item.productPromotionId }),
        quantity: item.quantity,
        unitPrice: item.unitPrice
      })),
      cashReceived: saleCommand.cashReceived,
      sendElectronicInvoice: Boolean(saleCommand.sendElectronicInvoice),
      paymentMethod: saleCommand.paymentMethod || 'CASH',
      // Only for CREDIT: the due date the cashier agreed with the customer (the server defaults to 30 days).
      creditDueDate: saleCommand.creditDueDate || null,
      // What the cashier saw: the server refuses the sale if today's prices give another total.
      ...(saleCommand.totalAmount != null && { totalAmount: saleCommand.totalAmount }),
      ...(saleCommand.discountAmount && { discountAmount: saleCommand.discountAmount }),
      // A store promotion travels as its id only: the server takes its amount and adds it to the discount.
      ...(saleCommand.promotionId != null && { promotionId: saleCommand.promotionId }),
      ...(saleCommand.payments && { payments: saleCommand.payments })
    }),
  });
}
