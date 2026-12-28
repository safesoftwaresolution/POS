import { useCallback, useState } from 'react';

const KEY = 'pos_auto_print_ticket';

/** Preferencia de ESTE equipo (la impresora es de la caja, no del local): imprimir el tiquete al registrar la venta. Por defecto, sí. */
export function readAutoPrint() {
  try {
    return localStorage.getItem(KEY) !== 'false';
  } catch {
    return true;
  }
}

export default function useAutoPrintTicket() {
  const [enabled, setEnabled] = useState(readAutoPrint);
  const change = useCallback((value) => {
    setEnabled(value);
    try {
      localStorage.setItem(KEY, value ? 'true' : 'false');
    } catch { /* sin almacenamiento: la preferencia dura hasta recargar */ }
  }, []);
  return [enabled, change];
}
