# Eskerra Go Android Lab

Run `./lab/android/lab` from this repository. Use the same command in every agent
session. The lab lives in `${XDG_DATA_HOME:-$HOME/.local/share}/eskerra-go/android-lab`
and survives reboots and checkout changes. Start it again after a reboot.

## Provision and run

Use Fedora x86-64 with KVM, Python 3.9+, JDK 17, and the official Android SDK.
The CLI discovers the SDK from `sdk.dir` in `local.properties`, `ANDROID_HOME`,
`ANDROID_SDK_ROOT`, or the Linux Android Studio default. Install any missing SDK
packages using Android Studio or `sdkmanager`. This lab uses the Android Emulator,
platform-tools, command-line tools, Build Tools 35.0.0, the app's compile SDK, and
`system-images;android-36;google_apis_playstore;x86_64`. API 36 exercises modern
permission and lifecycle behavior on a Pixel 6 profile (1080 × 2400, 420 dpi).
The preinstalled Play Store image can be used with no account. The lab uses
the host GPU for graphics and requires KVM for CPU virtualization.

```bash
./lab/android/lab doctor
./lab/android/lab start                  # provisions on first use, then boots headless
./lab/android/lab update                 # build and replace the lab APK
./lab/android/lab launch
./lab/android/lab smoke
```

Use `start --visible` for a standalone emulator window. Stop first if switching
modes. `setup` provisions the disk and signing key without starting Android.
`wait` waits for boot completion and the package manager. `stop` shuts down the
verified AVD. The command serializes lab operations across checkouts.

## Development and verification

| Command | Purpose |
| --- | --- |
| `build`, `install`, `update` | Build the lab APK, install that APK, or perform both. Installation uses replacement and keeps the app's storage. |
| `launch`, `restart` | Start the main activity, or force-stop and start it again. |
| `screenshot FILE`, `ui` | Capture PNG or print the foreground accessibility hierarchy. |
| `tap-text LABEL`, `input tap X Y`, `input swipe X1 Y1 X2 Y2 MS` | Interact with the current window. Use current bounds from `ui`. |
| `input text TEXT`, `input keyevent KEYCODE` | Enter simple text (use `%s` for spaces) or press a key. |
| `logs`, `crashes` | Read the current Android log buffers or just the crash buffer. |
| `smoke`, `test [--class CLASS]` | Exercise foreground/background return or run the existing AndroidX runner on the lab. |
| `test --arm64-profile --class CLASS` | Run the release-derived ARM64 search probe in its separate test package through the emulator's native bridge. |
| `network offline\|online`, `notifications allow\|deny` | Simulate loss of connectivity or change the app's notification permission. |
| `rotate`, `display WIDTHxHEIGHT\|status\|reset` | Exercise orientation and alternate screen bounds. |
| `share-fixture` | Open a share intake draft with the checked-in synthetic Markdown. Save it through the UI. |
| `snapshots`, `save NAME`, `restore NAME --confirm Eskerra_Lab` | List, save, or revert emulator state. |
| `reset --confirm Eskerra_Lab` | With the lab stopped, explicitly boot it with Android userdata wiped. Back up the stopped AVD directory first if you need to preserve its snapshots. |

Create and use `lab/android/artifacts/` for screenshots, hierarchies, and logs. Run
`python3 -m unittest discover -s lab/android -v` for the host-side safety tests.
AndroidX is already installed in the project and covers app-private storage,
workspaces, credentials, notifications, and JGit. Built-in UI Automator and
ADB input cover the smoke and exploratory loop. Instrumentation targets a separate
`com.eskerra.go.lab.testbed` install because existing tests modify app settings.
Run `build` again before manually installing after `test`, or just use `update`. Add AndroidX regression tests
for app behaviors that need repeatability. The lab has no Maestro dependency.

For a reusable baseline, install the lab APK and initialize a local workspace
named **Eskerra Lab** through the onboarding screen. Run `share-fixture`, save the
draft after entering a title on its first line, and verify it is in the Inbox. Save `baseline-synthetic`. A fresh onboarding
test starts from a pre-onboarding snapshot or an explicitly reset AVD. For
updates and migrations, retain the old version's userdata and run `update`
without restoring a snapshot between versions. For offline testing, keep the
workspace local or use a dedicated synthetic remote. Restore network, display,
and notification settings after each experiment as needed.

## Isolation and recovery

The CLI verifies the Linux QEMU process that owns the loopback console, its
persistent lab disk, the exact emulator serial and AVD name, and an online ADB
transport ID. A dedicated loopback ADB server and lab ADB key isolate discovery
and authentication from the workstation’s ordinary ADB server. The lab checks
that its server has USB and mDNS disabled. All app and input operations target that transport. A port
collision, unknown device, or unavailable lab stops the command. Never use
unscoped ADB or Gradle connected-device tasks for lab work. The lab does not
require USB debugging on a phone.

Lab builds opt into the `com.eskerra.go.lab` ID and a dedicated local debug key.
The launch component retains its Kotlin namespace. Android isolates the
workspace, DataStore, app Keystore, and permissions by package. The manifest's
startup provider is keyed by application ID and the app's share target is an
activity intent filter. Lab builds emit no Sentry telemetry via the configured
DSN. Ordinary debug, profile, and release variants retain their existing
configuration. Keep production keys, real remotes, vaults, and personal
accounts out of the emulator.

If installation fails, read the package manager error, confirm the APK and
keystore belong to this lab, and check the installed version against the APK.
Restore the original lab key if it was displaced. For version downgrades,
restore a compatible snapshot when the test specifically needs old state.
Routine install, update, launch, and test never clear or uninstall the app.

Keep the baseline, signing key, and ADB key in the private lab directory. Named snapshots
include disk and memory and can be invalidated by SDK, image, or AVD changes.
Save current work under a separate name before restoring. Normal starts resume the last Quick Boot state when compatible. Named snapshots
are loaded only by an explicit restore. Investigate boot issues using
`emulator.log` in the lab state directory. If an unknown emulator occupies the
lab port, ask its owner to free it. If KVM or user-directory access is blocked
by the agent sandbox, request host execution under the same workstation user.
Seek human help for host permissions or recovery requiring a missing signing
key. Do not change host security settings for routine testing.
