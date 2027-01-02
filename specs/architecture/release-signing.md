# Permanent local release signing (Play-independent)

Eskerra Go is distributed directly as a locally built APK rather than through the Google Play Store. To keep Android upgrades, App Links (`https://eskerra.com/.well-known/assetlinks.json`), and app data stable across years, computers, and Git worktrees, regular phone builds are signed with a single permanent, dedicated keystore stored **outside** the repository.

## Storage location and worktree sharing

By default, Gradle reads the release signing configuration from:

```text
${XDG_CONFIG_HOME:-$HOME/.config}/eskerra-go/signing/
├── eskerra-go-release.jks   (chmod 600, PKCS12, RSA 4096-bit, 10 000 days)
└── signing.properties       (chmod 600, never committed to Git)
```

`signing.properties` contains:

```properties
storeFile=/absolute/path/to/eskerra-go-release.jks
storePassword=<secret>
keyAlias=eskerra-go-release
keyPassword=<secret>
```

Because this path lives under the user's XDG config directory rather than inside a checkout, **every Git worktree** automatically signs `:app:assembleRelease` with the exact same certificate. To override the path for a specific invocation, pass `-PeskerraReleaseSigningConfig=/path/to/signing.properties` or set `ESKERRA_RELEASE_SIGNING_CONFIG`.

## Isolation guarantees

- **CI**: When `CI=true` (or when `signing.properties` is absent), Gradle skips `eskerraRelease` and leaves `:app:assembleRelease` unsigned. CI never needs or sees release signing secrets.
- **Android Lab**: When `-PeskerraLabKeystore=...` is set by `./lab/android/lab`, Gradle uses the dedicated `eskerraLab` keystore and `.lab` / `.lab.testbed` `applicationIdSuffix`. Release signing is never activated for Lab builds.
- **Debug builds**: `./scripts/gradle.sh :app:assembleDebug` continues to use the standard Android debug keystore unchanged.

## Regular build and install procedure

Connect your phone (or set `ANDROID_SERIAL` for wireless debugging) and run:

```bash
./scripts/install-release.sh
```

The script verifies that the external `signing.properties` exists, refuses to target an emulator, builds `:app:assembleRelease`, confirms a signed `app-release.apk` was produced, installs it with `adb install -r`, and launches `com.eskerra.go/.MainActivity`.

## Backup and restore on another computer

Losing `eskerra-go-release.jks` or its password means future APKs can no longer upgrade an existing phone installation in place and `assetlinks.json` would have to be rotated.

### Backing up

1. Store **both** `~/.config/eskerra-go/signing/eskerra-go-release.jks` (as a file attachment) and the contents of `~/.config/eskerra-go/signing/signing.properties` in an encrypted password manager (e.g. Bitwarden, KeePassXC, 1Password) or encrypted offline backup.
2. Also record the public SHA-256 certificate fingerprint in the same entry for quick verification.
3. Never commit either file to Git, copy them into a vault, or paste passwords into logs, issues, or PRs.

### Restoring on a new computer

```bash
umask 077
mkdir -p ~/.config/eskerra-go/signing
chmod 700 ~/.config/eskerra-go/signing
# Copy eskerra-go-release.jks and signing.properties into ~/.config/eskerra-go/signing/
# Update storeFile= in signing.properties if your username/home path changed.
chmod 600 ~/.config/eskerra-go/signing/eskerra-go-release.jks \
          ~/.config/eskerra-go/signing/signing.properties
```

Verify the restored certificate matches `https://eskerra.com/.well-known/assetlinks.json` without printing the password:

```bash
PW="$(grep '^storePassword=' ~/.config/eskerra-go/signing/signing.properties | cut -d= -f2-)"
keytool -list -v -keystore ~/.config/eskerra-go/signing/eskerra-go-release.jks \
  -alias eskerra-go-release -storepass "$PW" | grep -E "Owner:|Valid from:|SHA256:"
unset PW
```

## One-time migration from a debug-signed installation

Android forbids upgrading an installed package (`com.eskerra.go`) when the signing certificate changes (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), and `AndroidManifest.xml` sets `android:allowBackup="false"`. Migrating from a debug-signed build to the permanently signed release build therefore requires a clean one-time uninstall + install.

### What is safe in Git vs. local-only on the phone

| Data | Location | Survives reinstall? |
|---|---|---|
| Notes, Inbox, Noteflows, Boards, `.eskerra/settings-shared.json` (incl. R2 config) | Git repository | **Yes** — once every repository is synced with 0 unpushed changes |
| Configured repository list (URLs, branches, active repo) | `workspaceDataStore` (device-only) | No — re-add repositories after install |
| Git Personal Access Tokens (PATs) | Android Keystore (`AndroidKeystoreTokenCipher`) | No — re-enter PAT per repository |
| Device display name (`displayName`) | `vaultLocalDataStore` | No — re-enter in Settings |
| Notification switch (`notificationsEnabled`) | SharedPreferences | No — re-enable in Settings |
| Active noteflow/Board & recent notes list | `todayHubDataStore` / `recentNotesDataStore` | No — recreated on use |
| FTS5 index, registry/inbox/hub snapshots, downloaded R2 binaries | App cache / files | Rebuilt/re-synced automatically |

### Step-by-step migration checklist

1. **Sync every repository in the current debug app**: open **More → Repositories**, trigger Sync, and confirm **every** repository shows synced with **0 unpushed notes** and no unresolved conflicts or unsaved editor drafts.
2. **Note local-only settings**: make sure you have your Git repository URL(s), branch name(s), PAT(s), device display name, and preferred notification setting handy.
3. **Verify `assetlinks.json` is live** on `https://eskerra.com/.well-known/assetlinks.json` with the permanent SHA-256 fingerprint.
4. **Uninstall the old debug-signed app** (explicit manual step on your phone or via `adb uninstall com.eskerra.go`).
5. **Install the permanently signed release APK**:
   ```bash
   ./scripts/install-release.sh
   ```
6. **Re-connect your repository(ies)** in Eskerra Go (clone from Git remote with PAT), re-set your device name and notification preference if desired.
7. **Verify App Links**:
   ```bash
   adb shell pm get-app-links com.eskerra.go
   ```
   Confirm `eskerra.com: verified`. All future updates via `./scripts/install-release.sh` will now upgrade in place without losing any app state.
