import { useCallback, useState } from 'react';

function read(key, fallback) {
  try {
    const raw = sessionStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

/** `useState` that survives a reload of the tab. Not for tokens or personal data. */
export default function useSessionState(key, initial) {
  const [state, setState] = useState(() => ({ key, value: read(key, initial) }));
  const value = state.key === key ? state.value : read(key, initial);

  const setValue = useCallback((update) => {
    setState((current) => {
      const base = current.key === key ? current.value : read(key, initial);
      const next = typeof update === 'function' ? update(base) : update;
      try {
        sessionStorage.setItem(key, JSON.stringify(next));
      } catch {
        // Full or blocked storage: the value still lives in memory.
      }
      return { key, value: next };
    });
    // `initial` is only the fallback for an empty key; callers pass literals.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  return [value, setValue];
}
