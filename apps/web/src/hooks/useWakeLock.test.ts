import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { renderHook, act, cleanup } from '@testing-library/preact';
import { useWakeLock } from './useWakeLock';

type WakeLockApi = { request: (type?: WakeLockType) => Promise<WakeLockSentinel> };

function setWakeLock(api: WakeLockApi | undefined): void {
  (navigator as unknown as { wakeLock?: WakeLockApi }).wakeLock = api;
}

function makeSentinel(): WakeLockSentinel {
  return {
    release: async () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => true,
    released: false,
    type: 'screen',
    onrelease: null,
  } as unknown as WakeLockSentinel;
}

function setVisibility(state: DocumentVisibilityState): void {
  Object.defineProperty(document, 'visibilityState', { value: state, configurable: true });
}

// Without this every mounted hook leaves its visibilitychange listener on the shared
// document, and a later dispatch fires all of them.
afterEach(cleanup);

beforeEach(() => {
  vi.restoreAllMocks();
  setWakeLock({ request: async () => makeSentinel() });
});

describe('useWakeLock', () => {
  it('is a silent no-op when wakeLock is missing', () => {
    setWakeLock(undefined);
    expect(() => renderHook(() => useWakeLock(true))).not.toThrow();
  });

  it('requests a screen lock while a download is running', async () => {
    const req = vi.fn().mockResolvedValue(makeSentinel());
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(true));
    await act(async () => {});
    expect(req).toHaveBeenCalledWith('screen');
  });

  it('does not ask for a lock when nothing is downloading', async () => {
    // The lock exists to keep a phone awake through a transfer, not to keep its screen
    // on forever. Holding it for the whole life of the tab drains the battery of a
    // phone that is only being used to look at the file list.
    const req = vi.fn().mockResolvedValue(makeSentinel());
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(false));
    await act(async () => {});
    expect(req).not.toHaveBeenCalled();
  });

  it('releases the lock when the download finishes', async () => {
    const release = vi.fn().mockResolvedValue(undefined);
    const sentinel = { ...makeSentinel(), release } as unknown as WakeLockSentinel;
    setWakeLock({ request: vi.fn().mockResolvedValue(sentinel) });
    const { rerender } = renderHook((props: { active: boolean }) => useWakeLock(props.active), {
      initialProps: { active: true },
    });
    await act(async () => {});
    expect(release).not.toHaveBeenCalled();

    await act(async () => rerender({ active: false }));
    expect(release).toHaveBeenCalled();
  });

  it('takes the lock again when a download starts', async () => {
    const req = vi.fn().mockResolvedValue(makeSentinel());
    setWakeLock({ request: req });
    const { rerender } = renderHook((props: { active: boolean }) => useWakeLock(props.active), {
      initialProps: { active: false },
    });
    await act(async () => {});
    expect(req).not.toHaveBeenCalled();

    await act(async () => rerender({ active: true }));
    expect(req).toHaveBeenCalledWith('screen');
  });

  it('does not touch the API at all when the browser lacks it', () => {
    // setWakeLock(undefined) leaves the property present; the early return is keyed on the
    // property existing, so it has to actually be removed to exercise that path.
    delete (navigator as unknown as { wakeLock?: WakeLockApi }).wakeLock;
    expect(() => renderHook(() => useWakeLock(true))).not.toThrow();
    expect('wakeLock' in navigator).toBe(false);
  });

  it('survives a rejected request', async () => {
    // Safari refuses the lock in a background tab. That must not surface to the user.
    const req = vi.fn().mockRejectedValue(new Error('denied'));
    setWakeLock({ request: req });
    expect(() => renderHook(() => useWakeLock(true))).not.toThrow();
    await act(async () => {});
    expect(req).toHaveBeenCalled();
  });

  it('re-acquires the lock when the tab becomes visible again', async () => {
    // Backgrounding a tab releases the lock, so returning to it has to ask again -- otherwise
    // the phone sleeps mid-transfer.
    const req = vi.fn().mockResolvedValue(null as unknown as WakeLockSentinel);
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(true));
    await act(async () => {});
    expect(req).toHaveBeenCalledTimes(1);

    setVisibility('visible');
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(req).toHaveBeenCalledTimes(2);
  });

  it('does not re-acquire while a lock is already held', async () => {
    const req = vi.fn().mockResolvedValue(makeSentinel());
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(true));
    await act(async () => {});

    setVisibility('visible');
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(req).toHaveBeenCalledTimes(1);
  });

  it('does not re-acquire when the tab becomes visible and nothing is downloading', async () => {
    // The listener is only there to serve a running download.
    const req = vi.fn().mockResolvedValue(makeSentinel());
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(false));
    await act(async () => {});

    setVisibility('visible');
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(req).not.toHaveBeenCalled();
  });

  it('does not ask twice while the first request is still pending', async () => {
    // Two requests would leave the first sentinel orphaned: the second answer
    // overwrites the pointer and the first is never released, so the screen stays awake
    // forever with nothing to show for it.
    let answer: (s: WakeLockSentinel) => void = () => {};
    const req = vi
      .fn()
      .mockImplementation(() => new Promise<WakeLockSentinel>((r) => (answer = r)));
    setWakeLock({ request: req });
    const { unmount } = renderHook(() => useWakeLock(true));
    await act(async () => {});
    expect(req).toHaveBeenCalledTimes(1);

    setVisibility('visible');
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(req).toHaveBeenCalledTimes(1);

    const release = vi.fn().mockResolvedValue(undefined);
    answer({ ...makeSentinel(), release } as unknown as WakeLockSentinel);
    await act(async () => {});
    unmount();
    expect(release).toHaveBeenCalled();
  });

  it('takes the lock again when the browser drops it while the page is in front', async () => {
    // The sentinel announces the release. If the page is visible the lock is asked for
    // again straight away; if it is hidden, the tab becoming visible again does it.
    let onRelease: (() => void) | null = null;
    const sentinel = {
      ...makeSentinel(),
      addEventListener: (type: string, fn: () => void) => {
        if (type === 'release') onRelease = fn;
      },
    } as unknown as WakeLockSentinel;
    const req = vi.fn().mockResolvedValue(sentinel);
    setWakeLock({ request: req });
    renderHook(() => useWakeLock(true));
    await act(async () => {});
    expect(req).toHaveBeenCalledTimes(1);

    setVisibility('visible');
    await act(async () => {
      onRelease?.();
    });
    expect(req).toHaveBeenCalledTimes(2);
  });

  it('releases the lock and unsubscribes on unmount', async () => {
    const release = vi.fn().mockResolvedValue(undefined);
    const sentinel = { ...makeSentinel(), release } as unknown as WakeLockSentinel;
    setWakeLock({ request: vi.fn().mockResolvedValue(sentinel) });
    const removeSpy = vi.spyOn(document, 'removeEventListener');
    const { unmount } = renderHook(() => useWakeLock(true));
    await act(async () => {});
    unmount();
    expect(release).toHaveBeenCalled();
    expect(removeSpy).toHaveBeenCalledWith('visibilitychange', expect.any(Function));
  });
});
