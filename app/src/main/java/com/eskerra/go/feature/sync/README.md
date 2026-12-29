# feature/sync

## Purpose

Syncing, as the user meets it: the manual sync screen, the merged Sync settings
screen (remote/branch/token, vault R2 config, this-device name, downloaded
binaries), and the app-facing entry points that request a sync. *When* it runs is
decided by `core/usecase/VaultSyncCoordinator`. The slice runs no Git itself — the engine and the
process-wide locks live in `data/git`, reached through `core/usecase`; see
[`specs/architecture/sync-hardening-and-recovery.md`](../../../../../../../../../specs/architecture/sync-hardening-and-recovery.md).

## Key files

- `AppSyncViewModel.kt` — app-scoped sync state: feeds the sync screen and the
  shell's status dot, and owns `requestAutoSync()` (boot, foreground return) and
  `requestSyncAfterWrite()` (bundled). The latter's generation and unavailable
  callbacks let the dated-note reader track its own write through durable sync
  completion without owning sync state itself.
- `BinariesViewModel.kt` — the "Downloaded binaries" tile: lists on-device
  binaries and runs their manual sync.
- `SyncSettingsViewModel.kt` — remote URI, branch, and replacement token;
  save / test-connection / clear.
- `VaultSettingsViewModel.kt` — vault-level R2 credentials plus the local-only
  display and device names; splits one form across two stores.
- `SyncScreen.kt` / `SyncSettingsScreen.kt` / `SyncSettingsSections.kt` /
  `BinariesTile.kt` — stateless screens and tiles; one `*UiState.kt` each.
- `SyncSpinnerVisibility.kt` — `holdTrueAtLeast`, the anti-flash operator of the
  pull-to-refresh indicator.
- `SyncWarningPermission.kt` — asks for the notification permission.

## State owner

Each ViewModel owns its own `StateFlow` and nothing else's. Since Q1 batch 6
the *sync operation* state lives here too: `AppSyncViewModel` is the single
source of truth for sync progress, and `app/` keeps only the composition-root
wiring that constructs it. Do not introduce a second holder of sync progress
anywhere. The shell dot derives from the durable sync record (`core/model/SyncDot.kt`).

**Settings slice decision (2026-08-08):** there is deliberately **no
`feature/settings/`**. Settings today are sync-centric — remote, token, R2,
device name — so they live with the sync UI. Revisit only when parity P2
(settings-document adoption) gives settings real domain content of its own.

## Tests to run

`./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.sync.*"`

The AppSync tests carry the slice's fakes (`FakeRemoteSyncRepository.kt`, which
also declares `FakeRegistryRepository`); `app/`'s `ReconcileWorkspaceConfigTest`
imports the former. **`SyncSettingsViewModel` and `BinariesViewModel` have no
tests yet** — a known gap, tracked under Follow-ups in
`specs/plans/make-slices-real.md`; any change to either should arrive with one.

## What not to touch

- **Requests are recorded before the preflight.** A blocked sync stays pending
  and the worker reports why. A vault with a blank `remoteUri` refreshes its
  status, and still requests the sync of the other repositories.
- **Secrets must not leak into displayed state.** `RemoteSyncSettingsUiState`
  exposes `hasStoredCredential`, never the stored token — `replacementToken`
  is write-only input, and `saveSettings()` resets it to `""` from freshly
  reloaded settings on success. Do not "preserve the user's input" there.
- **`clearSettings()` clears remote config, not notes** — its message promises
  "Local notes are unchanged"; keep it that way.
- **`VaultSettingsViewModel.save()` writes two stores** (vault `EskerraSettings`
  via `saveVaultSettings`, device-local names via `saveLocalSettings`) and
  builds the shared object through `buildEskerraSettingsFromForm(previousShared
  = lastShared)` so untouched remote fields survive. Do not construct
  `EskerraSettings` inline — that silently drops fields written by another
  client.
- **`holdTrueAtLeast` delays only the `true` → `false` edge.** `false` passes
  through immediately; the behavior is pinned by `SyncSpinnerVisibilityTest`.
- No Git from this slice — no JGit calls, no direct file writes. Every mutation
  goes through a use case, so the process-wide git locks stay in charge.

See [`specs/adr/001-hybrid-layering-and-feature-slices.md`](../../../../../../../../../specs/adr/001-hybrid-layering-and-feature-slices.md)
for the placement rules this slice follows.
