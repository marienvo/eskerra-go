#!/usr/bin/env bash
# Build, install, and launch on a physical Android device. Use ANDROID_SERIAL
# to select a specific phone, for example when using wireless debugging.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if ! command -v adb >/dev/null 2>&1; then
  echo "install-debug: adb not found. Install Android SDK platform-tools and add them to PATH." >&2
  exit 1
fi

serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]] && ! serial="$(adb -d get-serialno)"; then
  echo "install-debug: connect one phone with USB debugging or set ANDROID_SERIAL to its adb serial." >&2
  exit 1
fi
if [[ "$serial" == emulator-* ]]; then
  echo "install-debug: use ./lab/android/lab update and launch for the lab emulator." >&2
  exit 1
fi
if [[ -z "$serial" || "$(adb -s "$serial" get-state)" != device ]]; then
  echo "install-debug: selected phone is not ready. Check its connection and debugging authorization." >&2
  exit 1
fi

echo "install-debug: targeting $serial"
./scripts/gradle.sh :app:assembleDebug
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" shell am start -n com.eskerra.go/.MainActivity
