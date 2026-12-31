/**
 * Borradores del POS ("En espera"). Viven en este navegador, por local y usuario, y guardan solo el ID del cliente:
 * nada de datos personales en el equipo.
 */
export const heldTicketsKey = (user) => `pos:${user?.storeId ?? ''}:${user?.username ?? ''}:held`;

// Sin espacio o con el almacenamiento bloqueado los borradores siguen en memoria mientras dure la pestaña.
const unsaved = new Map();

export function readHeldTickets(key) {
  if (unsaved.has(key)) return unsaved.get(key);
  try {
    // Antes se guardaban por pestaña: los que sigan ahí pasan al almacenamiento duradero.
    const raw = localStorage.getItem(key) ?? sessionStorage.getItem(key);
    const tickets = raw ? JSON.parse(raw) : [];
    return Array.isArray(tickets) ? tickets : [];
  } catch {
    return [];
  }
}

export function writeHeldTickets(key, tickets) {
  try {
    localStorage.setItem(key, JSON.stringify(tickets));
    sessionStorage.removeItem(key);
    unsaved.delete(key);
  } catch {
    unsaved.set(key, tickets);
  }
}

/**
 * Nombre automático del borrador: un consecutivo por local y cajero que empieza de nuevo cada día. Nunca baja del
 * mayor que siga guardado, para que un borrador de ayer no quede con el mismo número que uno de hoy.
 */
export function nextTicketName(key, held) {
  const sequenceKey = `${key}:seq`;
  const day = new Date().toDateString();
  let last = 0;
  try {
    const saved = JSON.parse(localStorage.getItem(sequenceKey));
    if (saved?.day === day) last = saved.last;
  } catch {
    // Sin consecutivo legible se sigue desde los borradores guardados.
  }
  const inUse = held.map((ticket) => Number(/^Venta (\d+)$/.exec(ticket.name)?.[1] ?? 0));
  const next = Math.max(last, ...inUse) + 1;
  try {
    localStorage.setItem(sequenceKey, JSON.stringify({ day, last: next }));
  } catch {
    // Con el almacenamiento bloqueado el número sale de los borradores en memoria.
  }
  return `Venta ${next}`;
}

export const heldTicketLabel = (ticket) => ticket.name || ticket.time;
