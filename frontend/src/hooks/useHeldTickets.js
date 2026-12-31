import { useCallback, useEffect, useState } from 'react';
import { heldTicketsKey, readHeldTickets, writeHeldTickets } from '../utils/heldTickets';

/**
 * Tickets en espera del cajero. Cada cambio parte de lo guardado, no de lo que tiene esta pestaña, para que dos
 * pestañas abiertas no se pisen los borradores.
 */
export default function useHeldTickets(user) {
  const key = heldTicketsKey(user);
  const [state, setState] = useState(() => ({ key, tickets: readHeldTickets(key) }));
  const tickets = state.key === key ? state.tickets : readHeldTickets(key);

  useEffect(() => {
    const onStorage = (event) => {
      if (event.key === key) setState({ key, tickets: readHeldTickets(key) });
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, [key]);

  const update = useCallback((change) => {
    const next = change(readHeldTickets(key));
    writeHeldTickets(key, next);
    setState({ key, tickets: next });
  }, [key]);

  return [tickets, update];
}
