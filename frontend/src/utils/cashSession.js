/**
 * Cómo se lee la diferencia de un arqueo (contado menos esperado): sin diferencia cuadra, negativa falta y positiva sobra.
 * `tone` usa los mismos nombres que `Badge`.
 */
export function describeDifference(difference, formatMoney) {
  const diff = Number(difference);
  if (difference === null || difference === undefined || difference === '' || Number.isNaN(diff)) return null;
  if (diff === 0) return { tone: 'success', text: 'La caja cuadra exactamente.' };
  if (diff < 0) return { tone: 'danger', text: `Faltan ${formatMoney(Math.abs(diff))} en caja.` };
  return { tone: 'warning', text: `Sobran ${formatMoney(diff)} en caja.` };
}

/** Un cierre con diferencia necesita una nota que lo explique (el servidor también lo exige). */
export function closeNeedsNote(difference, note) {
  const diff = Number(difference);
  return Number.isFinite(diff) && diff !== 0 && !String(note ?? '').trim();
}

const FORGOTTEN_AFTER_MS = 12 * 60 * 60 * 1000;

/**
 * Caja que quedó abierta de un día anterior. Las 12 horas evitan avisar a un turno nocturno que apenas cruzó la
 * medianoche.
 */
export function isForgottenSession(session, now = new Date()) {
  if (!session?.openedAt) return false;
  const openedAt = new Date(session.openedAt);
  return openedAt.toDateString() !== now.toDateString() && now - openedAt >= FORGOTTEN_AFTER_MS;
}
