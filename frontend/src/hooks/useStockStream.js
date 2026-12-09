import { useEffect, useRef } from 'react';
import { API_BASE_URL } from '../services/http';

const RETRY_MIN_MS = 2000;
const RETRY_MAX_MS = 30000;

/**
 * Listens to the store's stock changes (server-sent events) and calls `onStock({ productId, quantityAvailable })`.
 * `onResync` runs every time the connection comes back after a drop, because events sent meanwhile are lost.
 * The cookie session authenticates the stream. If the browser gives up (for example an expired session) it retries
 * with a growing delay; the periodic catalog refresh keeps working in the meantime.
 */
export default function useStockStream(onStock, onResync) {
  const handlers = useRef({ onStock, onResync });
  useEffect(() => { handlers.current = { onStock, onResync }; }, [onStock, onResync]);

  useEffect(() => {
    if (typeof EventSource === 'undefined') return undefined;
    let source = null;
    let timer = null;
    let delay = RETRY_MIN_MS;
    let hadDrop = false;
    let closed = false;

    const connect = () => {
      source = new EventSource(`${API_BASE_URL}/products/stock-stream`, { withCredentials: true });
      source.onopen = () => {
        delay = RETRY_MIN_MS;
        if (hadDrop) handlers.current.onResync?.();
        hadDrop = false;
      };
      source.addEventListener('stock', (e) => {
        try {
          handlers.current.onStock(JSON.parse(e.data));
        } catch {
          // A malformed event is ignored: the next catalog refresh corrects the figure.
        }
      });
      source.onerror = () => {
        hadDrop = true;
        // CLOSED: the browser will not retry by itself (HTTP error); try again later with backoff.
        if (source.readyState === EventSource.CLOSED && !closed) {
          source.close();
          timer = setTimeout(connect, delay);
          delay = Math.min(delay * 2, RETRY_MAX_MS);
        }
      };
    };

    connect();
    return () => {
      closed = true;
      clearTimeout(timer);
      source?.close();
    };
  }, []);
}
