# Changelog

All notable changes to postcard are recorded here, newest first. This project follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.4.1] - 2026-12-11

### Fixed

- The landing page filed the Windows native binary as a Windows installer -- it is
  called `postcard-windows-amd64.exe`, and the installer classifier answers `win`
  to anything ending in `.exe` -- so the page showed two native binaries instead of
  three, with the Windows one missing. The native binaries are now recognised
  first, and all three are offered.

## [0.4.0] - 2026-12-11

### Added

- The native binary is built for Windows as well, so all three platforms ship one:
  `postcard-linux-amd64`, `postcard-macos-arm64` and `postcard-windows-amd64.exe`. It is
  built, smoke-tested and uploaded the same way the other two are.

## [0.3.0] - 2026-12-11

### Added

- The backend builds as a single native binary, for the machines that have no JVM to
  run it on: a home server, a NAS, a container. It is the server and nothing else --
  the tray icon, the dashboard window and the embedded Chromium cannot exist in a
  native image, so the build switches the desktop off and the binary serves the same
  dashboard to a browser.
- The native binary is built on every push, smoke-tested there -- an image that
  builds is not an image that runs -- and published with each release as
  `postcard-linux-amd64` and `postcard-macos-arm64`.
- The landing page offers those binaries next to the installers, so the release assets
  are reachable from the site and not only from the Releases page.
- The native target that 0.2.0 removed, working this time: the dashboard bundle is
  declared as a resource of the image, the reflection metadata comes from the tracing
  agent rather than from hand, and the desktop is compiled out of the binary instead
  of being carried into it and left to fail at run time.

## [0.2.0] - 2026-12-09

### Security

- Each client is now authorized separately. Verifying the PIN once used to open the file list
  and downloads for every device on the network, permanently, which also made the
  three-strike lockout meaningless.
- The WebSocket is gated on the PIN. It previously sent every filename, size and hash, plus
  the shared clipboard text, to anyone who opened a socket.
- State-changing requests and WebSocket upgrades must come from the dashboard's own origin,
  so a website the host visits can no longer disable the PIN or upload files.
- The `Host` header is checked, which closes a DNS-rebinding path to the file list.
- Responses carry a content security policy, `nosniff`, `DENY` framing and `no-referrer`, and
  downloads are always `application/octet-stream` so an uploaded page cannot run on the
  dashboard's origin.
- Encrypted chunks are bound to their file and position, so they cannot be reordered,
  truncated, or spliced in from another file.
- The AES key and PIN no longer appear in the log, the tray tooltip, or the macOS system log.
- `--max-upload` is enforced by the server before anything reaches disk, and upload spooling
  moved inside the shared directory so a crash cannot strand files in the system temp folder.
- `POSTCARD_PIN` and `POSTCARD_AUTH_TOKEN` avoid putting secrets in `ps`.
- Serving a lockout no longer costs the next attempt: the three tries come back.

### Added

- A native macOS app. The dashboard renders in the operating system's own webview, inside a
  `postcard.app` window with a system tray icon, and the Chromium it uses is bundled so a first
  launch never needs the network. Installers are `.dmg`, `.msi` and `.deb`, built with
  `jpackage` around a stripped runtime.
- Signing and notarization on macOS are opt-in. With certificates configured the `.dmg` is
  signed, notarized and stapled; without them the build still produces an installer, unsigned,
  which is what every release so far has shipped.
- `--log-level` controls how much the server logs, and every line is dated. `POSTCARD_LOG_LEVEL`
  sets the same thing in the environment.
- The landing page gained social cards, icons, a sitemap and a single base path, and the release
  lookup it makes is cached, so a shared address is not rate limited.
- Releases publish a `SHASUMS256.txt` beside the installers and take their notes from this
  changelog. The workflow refuses to build when the tag and the project version disagree.
- The browser decrypts downloads. `--encrypt` previously produced files receivers could not
  open, because no browser code ever decrypted them.
- `--encrypt-owner` encrypts the host's own downloads too. By default the host is served
  plaintext, since it already holds the file and its own requests never reach the network.
- `--no-hotspot` refuses the hotspot fallback. When postcard cannot find a LAN address it
  can turn the computer's Wi-Fi into a hotspot, which reconfigures the machine's network and
  asks the operating system for administrator rights. `--no-hotspot` makes postcard fail
  with a message instead.
- Uploads show one row per file with progress, and can be cancelled.
- The dashboard says when it is not connected, and when clipboard text could not be sent.

### Fixed

- The embedded Chromium no longer makes network requests of its own.
- Cmd-Q on macOS runs the shutdown it was skipping, and the app quits promptly.
- The bundled runtime is stripped and the macOS bundle metadata corrected, and the legal notices
  ship inside the app instead of gating the `.dmg`.
- `--help` and `--version` exist and exit without starting a server.
- Files already in a `--path` directory can be downloaded. Any name containing a dot
  returned 400.
- WebSocket clients are no longer disconnected after 1,024 broadcasts.
- Quitting on macOS no longer crashes, and clicking the Dock icon raises the window.
- Range requests stream instead of buffering the range in memory, and no longer truncate
  above 2 GiB.
- The Windows installer is offered on the site. The download button looked for `.exe` while
  the build produces `.msi`, so it was dead on every release.
- The screen is no longer held awake for the whole life of the dashboard. The Web Wake
  Lock is taken while a download is running and given back as soon as it stops, so a
  phone left sitting on the file list is allowed to sleep.
- A malformed upload is answered with `400 invalid_upload` instead of a `500` and a stack
  trace in the log. It was always the client's mistake.
- When there is no network to serve from, macOS and Windows now get the steps for their
  own platform — Internet Sharing on macOS, Mobile hotspot on Windows — instead of the
  same generic sentence everywhere, and every path names `--host` as the way out.
- The comparison table follows the viewport instead of freezing at its first width.
- Distinct releases produce distinctly named installers.

### Removed

- The GraalVM native target. It could not serve the dashboard, and its CI drift check
  compared a directory that did not exist.
