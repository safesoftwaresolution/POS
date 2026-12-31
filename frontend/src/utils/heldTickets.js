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

export const heldTicketLabel = (ticket) => ticket.name || ticket.time;
