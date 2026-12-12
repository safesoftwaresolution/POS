import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import installPreloadReload, { RELOAD_WINDOW_MS } from './preloadReload';

let reload;
let uninstall;

beforeEach(() => {
  sessionStorage.clear();
  vi.useFakeTimers();
  reload = vi.fn();
  uninstall = installPreloadReload(reload);
});

afterEach(() => {
  uninstall();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

const failPreload = () => window.dispatchEvent(new Event('vite:preloadError', { cancelable: true }));

it('reloads once when a chunk fails to load', () => {
  failPreload();

  expect(reload).toHaveBeenCalledTimes(1);
});

it('does not reload again while the previous reload is recent, so it cannot loop', () => {
  failPreload();
  vi.advanceTimersByTime(RELOAD_WINDOW_MS - 1);
  failPreload();

  expect(reload).toHaveBeenCalledTimes(1);
});

it('reloads again for a later failure, such as the next redeploy', () => {
  failPreload();
  vi.advanceTimersByTime(RELOAD_WINDOW_MS);
  failPreload();

  expect(reload).toHaveBeenCalledTimes(2);
});

it('does not reload while offline, which would replace the app with the browser error page', () => {
  vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false);
  failPreload();

  expect(reload).not.toHaveBeenCalled();
});

it('does not reload when the guard cannot be stored', () => {
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
    throw new Error('blocked');
  });
  failPreload();

  expect(reload).not.toHaveBeenCalled();
});
