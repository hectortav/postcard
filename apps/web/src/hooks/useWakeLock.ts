import { useEffect } from 'preact/hooks';

/**
 * Hold the screen awake while something is running.
 *
 * <p>The lock is taken only while `active` is true, and given back the moment it
 * becomes false. It exists to keep a phone awake through a transfer, not to keep its
 * screen on forever: a dashboard left open on a phone should be allowed to sleep.
 *
 * <p>It is also re-taken when the tab comes back into view, because the browser drops
 * the lock whenever the page is hidden -- which is exactly what happens when the user
 * switches to another app to check something and comes back.
 */
export function useWakeLock(active: boolean) {
  useEffect(() => {
    if (!('wakeLock' in navigator)) return;
    let sentinel: WakeLockSentinel | null = null;
    // Set when the effect is torn down. A request that is still in flight then has to
    // give its lock straight back instead of leaving the screen held awake.
    let cancelled = false;

    const release = () => {
      const held = sentinel;
      sentinel = null;
      held?.release().catch(() => {});
    };

    const request = async () => {
      if (cancelled || sentinel) return;
      try {
        const asked = await navigator.wakeLock.request('screen');
        if (cancelled) {
          asked?.release().catch(() => {});
          return;
        }
        if (!asked) return;
        sentinel = asked;
        // The browser gives the lock up by itself when the page is hidden, and the only
        // way to find out is the sentinel saying so. Without this the lock looks held
        // forever and a returning tab never asks for it again.
        asked.addEventListener('release', () => {
          sentinel = null;
        });
      } catch {
        /* ignore */
      }
    };

    const onVisibility = () => {
      if (document.visibilityState === 'visible') void request();
    };

    if (active) {
      void request();
      document.addEventListener('visibilitychange', onVisibility);
    }
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', onVisibility);
      release();
    };
  }, [active]);
}
