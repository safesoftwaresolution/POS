import { fetchApi } from './http';

/** Turnos de caja: cada usuario abre la suya con un fondo inicial y la cierra contando el efectivo. */
export async function openCashSessionApi(openingFloat) {
  return await fetchApi('/cash-sessions/open', { method: 'POST', body: JSON.stringify({ openingFloat }) });
}

/** `{ required }`: si la tienda exige caja abierta para vender. */
export async function getCashAccessApi() {
  return await fetchApi('/cash-sessions/access');
}

/** La caja abierta del usuario con lo que va en este momento; `null` si no tiene una abierta. */
export async function getCurrentCashSessionApi() {
  try {
    return await fetchApi('/cash-sessions/current');
  } catch (err) {
    if (err.status === 404) return null;
    throw err;
  }
}

/** Lo que imprime la tirilla de cierre del turno (`CashClosingReportDto`). */
export async function getCashClosingReportApi(id) {
  return await fetchApi(`/cash-sessions/${id}/closing-report`);
}

export async function closeCashSessionApi(id, { countedCash, note }) {
  return await fetchApi(`/cash-sessions/${id}/close`, {
    method: 'POST',
    body: JSON.stringify({ countedCash, note: note || null }),
  });
}

// Dinero que entra o sale del cajón propio por fuera de las ventas. `type`: 'IN' | 'OUT'.
export async function addCashMovementApi({ type, amount, reason, category }) {
  return await fetchApi('/cash-sessions/current/movements', {
    method: 'POST',
    body: JSON.stringify({ type, amount, reason, category: category || null }),
  });
}

export async function getCashMovementsApi(sessionId) {
  return await fetchApi(`/cash-sessions/${sessionId}/movements`);
}

// Solo ADMINISTRATOR: cierra la caja que otro usuario dejó abierta. La nota es obligatoria.
export async function forceCloseCashSessionApi(id, { countedCash, note }) {
  return await fetchApi(`/cash-sessions/${id}/force-close`, {
    method: 'POST',
    body: JSON.stringify({ countedCash, note }),
  });
}

/** Turnos paginados (un vendedor solo recibe los suyos). */
export async function listCashSessionsApi({ dateFrom, dateTo, userId, status, page = 0, size = 20 } = {}) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (dateFrom) params.set('dateFrom', dateFrom);
  if (dateTo) params.set('dateTo', dateTo);
  if (userId) params.set('userId', String(userId));
  if (status) params.set('status', status);
  return await fetchApi(`/cash-sessions?${params.toString()}`);
}

// Solo ADMINISTRATOR y SUPERVISOR.
export async function getCashSummaryApi(dateFrom, dateTo) {
  const params = new URLSearchParams({ dateFrom, dateTo });
  return await fetchApi(`/cash-sessions/summary?${params.toString()}`);
}
