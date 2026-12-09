import { describe, it, expect, vi, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent, cleanup, act } from '@testing-library/preact';
import { App } from './App';

// The wake lock and the file list are replaced with recorders: the point of these is the
// wiring between them, not either of them on its own.
const { wakeLockActive, fileListProps } = vi.hoisted(() => ({
  wakeLockActive: [] as boolean[],
  fileListProps: {} as { onBusyChange?: (busy: boolean) => void },
}));

vi.mock('./hooks/useWebSocket', () => ({
  useWebSocket: () => ({ status: 'open', events: [], send: vi.fn() }),
}));
vi.mock('./hooks/useWakeLock', () => ({
  useWakeLock: (active: boolean) => {
    wakeLockActive.push(active);
  },
}));
vi.mock('./components/FileList', () => ({
  FileList: (props: { onBusyChange?: (busy: boolean) => void }) => {
    fileListProps.onBusyChange = props.onBusyChange;
    return null;
  },
}));
vi.mock('./lib/api', () => ({
  listFiles: vi.fn().mockResolvedValue([]),
  getClipboard: vi.fn().mockResolvedValue(''),
  uploadFile: vi.fn(),
  UploadError: class extends Error {},
}));
import { listFiles } from './lib/api';

afterEach(() => {
  cleanup();
  location.hash = '';
});

describe('App', () => {
  it('renders the three tabs', () => {
    render(<App />);
    expect(screen.getByText('Files')).toBeTruthy();
    expect(screen.getByText('Clipboard')).toBeTruthy();
    expect(screen.getByText('QR')).toBeTruthy();
  });
  it('hydrates the file list exactly once', async () => {
    vi.mocked(listFiles).mockClear();
    const orig = globalThis.fetch;
    globalThis.fetch = vi.fn(async () => new Response('{}')) as unknown as typeof fetch;
    render(<App />);
    await waitFor(() => expect(vi.mocked(listFiles)).toHaveBeenCalledTimes(1));
    globalThis.fetch = orig;
  });

  it('says so when the file list cannot be loaded', async () => {
    // Silence here meant a server that had gone away looked exactly like an empty share
    // directory: the page showed "No files yet" and never updated again.
    vi.mocked(listFiles).mockRejectedValueOnce(new Error('network'));
    const orig = globalThis.fetch;
    globalThis.fetch = vi.fn(async () => new Response('{}')) as unknown as typeof fetch;
    render(<App />);
    await waitFor(() =>
      expect(screen.getByRole('status').textContent).toMatch(/not connected|reconnecting/i),
    );
    globalThis.fetch = orig;
    vi.mocked(listFiles).mockResolvedValue([]);
  });
  it('gates the dashboard behind the PIN screen when the fragment carries one', () => {
    // `--pin` puts &pin= in the fragment. The fragment never reaches the server, so the page
    // uses it only to know that a PIN is required -- the digits still have to be verified.
    location.hash = '#key=abc&pin=1234';
    render(<App />);
    expect(screen.queryByText('Files')).toBeNull();
  });

  it('shows the dashboard directly when the fragment has no pin', () => {
    location.hash = '#key=abc';
    render(<App />);
    expect(screen.getByText('Files')).toBeTruthy();
  });

  it('switches the visible panel when a tab is selected', async () => {
    render(<App />);
    fireEvent.click(screen.getByText('QR'));
    await waitFor(() => {
      const qr = screen.getByText('QR').closest('[role=tab]');
      expect(qr?.getAttribute('aria-selected')).toBe('true');
    });
  });

  it('holds the screen awake only while a download is running', async () => {
    // The lock used to be taken when the page opened and never given back, so a phone
    // left sitting on the dashboard never slept. It has to follow the download state.
    render(<App />);
    expect(wakeLockActive.at(-1)).toBe(false);

    await act(async () => fileListProps.onBusyChange?.(true));
    expect(wakeLockActive.at(-1)).toBe(true);

    await act(async () => fileListProps.onBusyChange?.(false));
    expect(wakeLockActive.at(-1)).toBe(false);
  });
});

describe('the tab strip follows the ARIA tabs pattern', () => {
  it('links each tab to its panel and moves with the arrow keys', async () => {
    // All three tabs used to be in the tab order with no arrow handling and no aria-controls,
    // so a screen reader announced tabs it could not associate with anything.
    render(<App />);
    const tabs = screen.getAllByRole('tab');
    expect(tabs).toHaveLength(3);

    const panel = screen.getByRole('tabpanel');
    expect(tabs[0]!.getAttribute('aria-controls')).toBe(panel.getAttribute('id'));
    expect(panel.getAttribute('aria-labelledby')).toBe(tabs[0]!.getAttribute('id'));

    // Roving tabindex: exactly one tab is reachable with Tab.
    expect(tabs.filter((t) => t.getAttribute('tabindex') === '0')).toHaveLength(1);

    fireEvent.keyDown(tabs[0]!, { key: 'ArrowRight' });
    await waitFor(() =>
      expect(screen.getAllByRole('tab')[1]!.getAttribute('aria-selected')).toBe('true'),
    );

    fireEvent.keyDown(screen.getAllByRole('tab')[1]!, { key: 'End' });
    await waitFor(() =>
      expect(screen.getAllByRole('tab')[2]!.getAttribute('aria-selected')).toBe('true'),
    );

    fireEvent.keyDown(screen.getAllByRole('tab')[2]!, { key: 'Home' });
    await waitFor(() =>
      expect(screen.getAllByRole('tab')[0]!.getAttribute('aria-selected')).toBe('true'),
    );
  });
});
