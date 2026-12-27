# feature/inbox

## Purpose

The inbox page: show the capture notes of the active Today Hub its unread dated
notes, actions and due reminders (`core/inbox/ProjectInboxEntries.kt`), let the user select notes and delete them. Home shows their count and three of them. This slice owns the inbox screen and its
ViewModel; it does not own inbox scanning, note writing, or git sync.

## Key files

- `InboxScreen.kt` — composable screen; renders state, forwards selection and
  delete intents via callbacks.
- `InboxRows.kt` — one row per `InboxEntry` kind.
- `InboxPreviewItems.kt` — the count and the few rows on Home; `core/inbox/InboxPreview` picks them.
- `InboxEmptyState.kt` — the page with nothing in it.
- `InboxSelection.kt` — what is selected among the shown rows, and what may join it.
- `InboxSelectionBar.kt` — the count on top and the labelled actions at the bottom: move, snooze
  and delete (with confirmation) for notes, mark done for other rows.
- `InboxMoveButton.kt` — picks the Noteflow whose inbox receives the selection
  (`core/usecase/MoveInboxNotes`).
- `InboxDoneViewModel.kt` — owns the selection of rows to mark done.
- `InboxUiState.kt` — sealed UI state (`Loading`, `Content`, `Empty`, `Error`).
- `InboxViewModel.kt` — owns `uiState`/`selectedNoteIds`/`isDeleting`/
  `deleteError` as `StateFlow`; talks to `LoadInboxSummariesCached` and
  `DeleteInboxNotes` (`core/usecase`) and reads the active hub from
  `ActiveTodayHubStore`. No direct file I/O or JGit calls — those live in
  `data/notes` and `data/git` per the hybrid-layering ADR.

## State owner

`InboxViewModel` is the single source of truth for the visible inbox list and
the selection. It keeps the full cross-hub summary list privately and filters
it to the active hub folder; the screen is stateless and never derives or
caches list or selection state itself.

Deletes are single-flight (`isDeleting` gates re-entry) and only ever target
ids that are present in the current `Content` state.

## Tests to run

`./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.inbox.*"`

`InboxViewModelTest.kt` covers load/refresh, hub filtering, selection and
delete-error mapping; `InboxViewModelRegistryObservationTest.kt` covers
external registry updates; `InboxViewModelFeedbackLoopTest.kt` guards against
refresh loops. All use fakes — no Android framework, filesystem, or git.

## What not to touch

- The inbox↔sync boundary. Sync and every other writer refresh the shared
  `NoteRegistryCache` (`data/notes`); this slice only *observes*
  `LoadInboxSummariesCached.registryUpdates` so remote deletes drop out of the
  list. Do not make the ViewModel write to the registry, and do not remove
  that collector — it is the backstop when the Compose `inboxRefreshSignal`
  path is missed.
- Delete semantics and the remote-delete path (`DeleteInboxNotes`, registry
  refresh, commit/push) — shared infrastructure on the vault-write surface.
- Hub-scoped inbox rules (`InboxNotePath`, `TodayHubDiscovery` in `core/`) —
  this slice filters by hub folder, it does not define the layout.
- `AppInboxHost.kt`, `AppInboxRoute.kt` and `AppNoteflowHomeRoute.kt` in `app/` —
  app-level wiring (ViewModel construction and ownership, `inboxViewModelKey()`,
  refresh-signal plumbing); they intentionally stay in `app/`, not this slice.

See [`specs/architecture/sync-hardening-and-recovery.md`](../../../../../../../../../specs/architecture/sync-hardening-and-recovery.md)
for the sync/write rules this slice must not restate or bypass, and
[`specs/adr/001-hybrid-layering-and-feature-slices.md`](../../../../../../../../../specs/adr/001-hybrid-layering-and-feature-slices.md)
for the placement rules.
