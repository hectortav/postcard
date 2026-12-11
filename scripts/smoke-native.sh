#!/usr/bin/env bash
# Smoke-test a postcard native binary.
#
# The dashboard bundle is the part a native image most easily loses: it is a
# resource, not code, so an image built without the resource configuration serves
# a 404 where the dashboard should be. The API is the part that most easily
# loses its reflection metadata: Jackson serialises the file list by reflecting
# over a record, and an image without that metadata throws at the first request.
#
# Both are checked here, on the binary itself, before it is published.
#
# Usage: scripts/smoke-native.sh <path-to-postcard-binary>
set -euo pipefail

BINARY="${1:?usage: smoke-native.sh <path-to-postcard-binary>}"
[ -x "$BINARY" ] || { echo "smoke-native: $BINARY is not executable" >&2; exit 1; }

WORKDIR="$(mktemp -d)"
LOG="$WORKDIR/postcard.out"
SERVER_PID=""
cleanup() {
  [ -n "$SERVER_PID" ] && kill "$SERVER_PID" 2>/dev/null || true
  rm -rf "$WORKDIR"
}
trap cleanup EXIT

# No --headless: the native binary is the server, and it has to behave the way a
# user would run it. The desktop is compiled out of it, so there is no tray icon
# and no window; what it must not do is fall over trying to make one.
"$BINARY" --port auto --path "$WORKDIR/share" --no-browser >"$LOG" 2>&1 &
SERVER_PID=$!
url=""
for _ in $(seq 1 120); do
  if grep -q '^BIND ' "$LOG" 2>/dev/null; then
    url="$(grep -E '^BIND ' "$LOG" | head -1 | sed -E 's/^BIND //')"
    break
  fi
  kill -0 "$SERVER_PID" 2>/dev/null || break
  sleep 1
done

if [ -z "$url" ]; then
  echo "smoke-native: the binary never printed a BIND line" >&2
  cat "$LOG" >&2
  exit 1
fi
# The BIND line ends in a slash; the paths below start with one.
url="${url%/}"
echo "smoke-native: listening on $url"

# The build has to have switched the desktop off. A native image has no tray to
# install and no window to open, and the binary says so rather than failing
# quietly later.
grep -q "this build has no desktop" "$LOG" \
  || { echo "smoke-native: the binary did not report that it has no desktop" >&2; exit 1; }

# The dashboard, and every asset it references. Both live in the image as
# resources; a missing one is a 404.
status="$(curl -sS -o "$WORKDIR/index.html" -w '%{http_code}' "$url")"
[ "$status" = "200" ] || { echo "smoke-native: the dashboard returned $status" >&2; exit 1; }
grep -q '<div id="root">' "$WORKDIR/index.html" \
  || { echo "smoke-native: the dashboard HTML is not the app" >&2; exit 1; }

# The asset list is read out of the page that was served rather than hardcoded,
# because the JavaScript bundle's file name carries a content hash that changes
# with every build. Checking the hash-free name would check nothing.
#
# This is also the check that catches the loss it exists for: an image that lost
# the JavaScript still serves the HTML and the stylesheet, and the browser renders
# a blank page -- so the bundle has to be requested, not just the page.
assets="$(grep -o '/assets/[^"]*' "$WORKDIR/index.html" | sort -u)"
[ -n "$assets" ] || { echo "smoke-native: the dashboard page references no assets" >&2; exit 1; }
for src in $assets; do
  status="$(curl -sS -o /dev/null -w '%{http_code}' "$url$src")"
  [ "$status" = "200" ] || { echo "smoke-native: $src returned $status" >&2; exit 1; }
done

# The API. The file list is the one that needs Jackson's reflection metadata.
session="$(curl -sS "$url/api/session")"
echo "$session" | grep -q '"pinRequired"' \
  || { echo "smoke-native: /api/session did not answer: $session" >&2; exit 1; }

echo "hello postcard" > "$WORKDIR/hello.txt"
status="$(curl -sS -o "$WORKDIR/upload.json" -w '%{http_code}' \
  -F "file=@$WORKDIR/hello.txt" "$url/api/upload")"
[ "$status" = "200" ] || { echo "smoke-native: the upload returned $status" >&2; exit 1; }

files="$(curl -sS "$url/api/files")"
echo "$files" | grep -q 'hello.txt' \
  || { echo "smoke-native: the file list does not carry the upload: $files" >&2; exit 1; }

echo "smoke-native: the native binary serves the dashboard and the API"
