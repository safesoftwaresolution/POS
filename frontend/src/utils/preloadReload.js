const STORAGE_KEY = 'pos_preload_reload_at';

export const RELOAD_WINDOW_MS = 60_000;

/**
 * After a redeploy the open tab still asks for the old hashed chunks; reloading fetches the new `index.html`.
 * A second failure soon after is not a stale tab, so it is left to the error boundary instead of looping.
 * Returns a function that removes the listener.
 */
export default function installPreloadReload(reload = () => window.location.reload()) {
  const onPreloadError = () => {
    if (!navigator.onLine) return;
    try {
      const last = Number(sessionStorage.getItem(STORAGE_KEY));
      if (last && Date.now() - last < RELOAD_WINDOW_MS) return;
      sessionStorage.setItem(STORAGE_KEY, String(Date.now()));
    } catch {
      return; // Without storage there is no way to tell a loop apart.
    }
    reload();
  };
  window.addEventListener('vite:preloadError', onPreloadError);
  return () => window.removeEventListener('vite:preloadError', onPreloadError);
}
