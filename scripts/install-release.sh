#!/usr/bin/env bash
# Build the permanently signed release APK, install it on a physical Android
# device, and launch it. Signing config lives outside the repository so every
# worktree signs with the same certificate without storing secrets in Git.
#
# Use ANDROID_SERIAL to target a specific phone (e.g. wireless debugging).
# Use ESKERRA_RELEASE_SIGNING_CONFIG to override the default signing.properties path.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

CONFIG_PATH="${ESKERRA_RELEASE_SIGNING_CONFIG:-${XDG_CONFIG_HOME:-$HOME/.config}/eskerra-go/signing/signing.properties}"

if [[ ! -f "$CONFIG_PATH" ]]; then
  echo "install-release: signing config not found at $CONFIG_PATH" >&2
  echo "Run ./scripts/init-release-signing.sh once, or restore your backup (see specs/architecture/release-signing.md)." >&2
  exit 1
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "install-release: adb not found. Install Android SDK platform-tools and add them to PATH." >&2
  exit 1
fi

serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]] && ! serial="$(adb -d get-serialno)"; then
  echo "install-release: connect one phone with USB debugging or set ANDROID_SERIAL to its adb serial." >&2
  exit 1
fi
if [[ "$serial" == emulator-* ]]; then
  echo "install-release: refusing to target an emulator; use ./lab/android/lab for Android Lab." >&2
  exit 1
fi
if [[ -z "$serial" || "$(adb -s "$serial" get-state)" != device ]]; then
  echo "install-release: selected phone is not ready. Check its connection and debugging authorization." >&2
  exit 1
fi

echo "install-release: targeting $serial"
./scripts/gradle.sh :app:assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
if [[ ! -f "$APK" ]]; then
  echo "install-release: signed release APK was not produced at $APK." >&2
  echo "Verify storeFile, storePassword, keyAlias, and keyPassword in $CONFIG_PATH." >&2
  exit 1
fi

adb -s "$serial" install -r "$APK"
adb -s "$serial" shell am start -n com.eskerra.go/.MainActivity
