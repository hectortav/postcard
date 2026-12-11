import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, cleanup } from '@testing-library/preact';
import { Download } from './Download';

describe('Download', () => {
  const originalFetch = globalThis.fetch;
  const originalUA = Object.getOwnPropertyDescriptor(globalThis.navigator, 'userAgent');

  beforeEach(() => {
    Object.defineProperty(globalThis.navigator, 'userAgent', {
      value: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15',
      configurable: true,
    });
  });

  afterEach(() => {
    // Without this each test's render stays in the document, so a later getByText matches
    // elements from earlier tests.
    cleanup();
    globalThis.fetch = originalFetch;
    if (originalUA) Object.defineProperty(globalThis.navigator, 'userAgent', originalUA);
    vi.restoreAllMocks();
  });

  it('shows "Coming soon" when the release endpoint returns 404', async () => {
    globalThis.fetch = vi.fn(
      async () => new Response('Not Found', { status: 404 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByText(/coming soon/i)).toBeTruthy();
    });
    expect(screen.getByRole('link', { name: /github releases/i })).toBeTruthy();
  });

  it('shows "Coming soon" when the fetch rejects (network down)', async () => {
    globalThis.fetch = vi.fn(async () => {
      throw new TypeError('Failed to fetch');
    }) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByText(/coming soon/i)).toBeTruthy();
    });
  });

  it('renders three download buttons when a release is available', async () => {
    const body = {
      tag_name: 'v0.1.0',
      html_url: 'https://github.com/hectortav/postcard/releases/tag/v0.1.0',
      assets: [
        { name: 'postcard-0.1.0.dmg', browser_download_url: 'https://x/mac.dmg', size: 4_000_000 },
        { name: 'postcard-1.0.msi', browser_download_url: 'https://x/win.msi', size: 3_000_000 },
        {
          name: 'postcard-0.1.0.AppImage',
          browser_download_url: 'https://x/linux.AppImage',
          size: 5_000_000,
        },
      ],
    };
    globalThis.fetch = vi.fn(
      async () => new Response(JSON.stringify(body), { status: 200 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByRole('link', { name: /^download macos/i })).toBeTruthy();
    });
    expect(screen.getByRole('link', { name: /^download windows/i })).toBeTruthy();
    expect(screen.getByRole('link', { name: /^download linux/i })).toBeTruthy();
  });

  it('offers the native server binaries alongside the installers', async () => {
    // The release ships two kinds of asset now: the installers, and the server as
    // one native binary for a machine with no JVM. The page has to offer both,
    // and it has to say which is which -- the native binary is not an installer
    // for macOS, and offering it in the installer's place would be a lie.
    const body = {
      tag_name: 'v0.3.0',
      html_url: 'https://github.com/hectortav/postcard/releases/tag/v0.3.0',
      assets: [
        { name: 'postcard-0.3.0.dmg', browser_download_url: 'https://x/mac.dmg', size: 4_000_000 },
        { name: 'postcard-0.3.0.msi', browser_download_url: 'https://x/win.msi', size: 3_000_000 },
        {
          name: 'postcard-0.3.0.deb',
          browser_download_url: 'https://x/linux.deb',
          size: 5_000_000,
        },
        {
          name: 'postcard-macos-arm64',
          browser_download_url: 'https://x/mac-native',
          size: 56_000_000,
        },
        {
          name: 'postcard-linux-amd64',
          browser_download_url: 'https://x/linux-native',
          size: 57_000_000,
        },
      ],
    };
    globalThis.fetch = vi.fn(
      async () => new Response(JSON.stringify(body), { status: 200 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByRole('link', { name: /macos native server binary/i })).toBeTruthy();
    });
    expect(screen.getByRole('link', { name: /linux native server binary/i })).toBeTruthy();
    // The installers are still the three primary buttons.
    expect(screen.getByRole('link', { name: /^download macos/i })).toBeTruthy();
    expect(screen.getByRole('link', { name: /^download windows/i })).toBeTruthy();
    expect(screen.getByRole('link', { name: /^download linux/i })).toBeTruthy();
  });

  it('offers no native binaries when the release has none', async () => {
    // Releases cut before the native binary existed have only installers, and the
    // row must not appear empty: it would read as a download that never works.
    const body = {
      tag_name: 'v0.2.0',
      html_url: 'https://github.com/hectortav/postcard/releases/tag/v0.2.0',
      assets: [
        { name: 'postcard-0.2.0.dmg', browser_download_url: 'https://x/mac.dmg', size: 4_000_000 },
      ],
    };
    globalThis.fetch = vi.fn(
      async () => new Response(JSON.stringify(body), { status: 200 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByRole('link', { name: /^download macos/i })).toBeTruthy();
    });
    expect(screen.queryByRole('link', { name: /native server binary/i })).toBeNull();
  });

  it('shows the loading state before the fetch resolves', () => {
    let resolve: (r: Response) => void = () => {};
    globalThis.fetch = vi.fn(
      () =>
        new Promise<Response>((res) => {
          resolve = res;
        }),
    ) as unknown as typeof fetch;
    render(<Download />);
    expect(screen.getByText(/checking for the latest release/i)).toBeTruthy();
    resolve(new Response('Not Found', { status: 404 }));
  });
  it('shows "Coming soon" for a tagged release whose installers have not uploaded yet', async () => {
    // Between the tag landing and the installer jobs finishing, the API returns a real
    // release with an empty asset list. That is a different branch from a 404, and the page
    // must not offer three broken download buttons during that window.
    const body = {
      tag_name: 'v0.1.0',
      html_url: 'https://github.com/hectortav/postcard/releases/tag/v0.1.0',
      assets: [],
    };
    globalThis.fetch = vi.fn(
      async () => new Response(JSON.stringify(body), { status: 200 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    await waitFor(() => {
      expect(screen.getByText(/coming soon/i)).toBeTruthy();
    });
  });
  it('scales the size label to the asset', () => {
    // formatSize switches unit by magnitude. Every other test uses MB-sized installers, so
    // the smaller brackets never ran -- and a "0.0 MB" label on a small build looks broken.
    const body = {
      tag_name: 'v0.1.0',
      html_url: 'https://github.com/hectortav/postcard/releases/tag/v0.1.0',
      assets: [
        { name: 'postcard-0.1.0.dmg', browser_download_url: 'https://x/mac.dmg', size: 900 },
        { name: 'postcard-1.0.msi', browser_download_url: 'https://x/win.msi', size: 2048 },
        {
          name: 'postcard-0.1.0.deb',
          browser_download_url: 'https://x/linux.deb',
          size: 6_291_456,
        },
      ],
    };
    globalThis.fetch = vi.fn(
      async () => new Response(JSON.stringify(body), { status: 200 }),
    ) as unknown as typeof fetch;
    render(<Download />);
    return waitFor(() => {
      expect(screen.getByText(/900 B/)).toBeTruthy();
      expect(screen.getByText(/2\.0 KB/)).toBeTruthy();
      expect(screen.getByText(/6\.0 MB/)).toBeTruthy();
    });
  });
});
