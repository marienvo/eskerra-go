# Boot optimization

## Purpose

Reduce cold-start latency by avoiding blocking network Git work and repeated filesystem scans before the main shell is visible.

## App gate

The root gate resolves in three layers:

1. **DataStore read** — load persisted [WorkspaceConfig](app/src/main/java/com/eskerra/go/core/model/WorkspaceConfig.kt).
2. **Local gate** — [resolveAppGateState](app/src/main/java/com/eskerra/go/data/workspace/AppGateResolver.kt) checks path safety, workspace directory presence, and a valid `.git` tree. Runs on `Dispatchers.IO`.
3. **Optimistic fingerprint** — when stored [GateFingerprint](app/src/main/java/com/eskerra/go/core/model/GateFingerprint.kt) matches [GateFingerprintComputer.compute](app/src/main/java/com/eskerra/go/data/workspace/GateFingerprintComputer.kt), emit `Ready` immediately and validate on a background job.

### Fingerprint rules

Fingerprint input (no network):

- `relativePath`
- `setupCompletedAtEpochMs`
- configured `branch`
- `.git/HEAD` content
- `refs/heads/<branch>` object id when present

Persist fingerprint after:

- successful local gate resolution
- workspace setup complete
- branch/config reconciliation updates

Clear fingerprint when:

- async validation fails (gate downgrades to recoverable `NeedsSetup`)
- workspace metadata is cleared

### Branch reconciliation

[ReconcileWorkspaceSyncBranch](app/src/main/java/com/eskerra/go/core/usecase/ReconcileWorkspaceSyncBranch.kt) runs **after** the gate is `Ready`, from [App.kt](app/src/main/java/com/eskerra/go/app/App.kt). It must not block the root spinner. Manual sync still re-runs branch alignment before commit.

### Boot sync is gated on launch settlement

The boot vault sync fires from [AppBootEffects.kt](app/src/main/java/com/eskerra/go/app/AppBootEffects.kt) only once `launchSettled` is true **and** one frame has been rendered (`withFrameNanos { }`), exactly once per process (`shouldTriggerBootSync`). Gate `Ready` is *not* sufficient: it precedes the vault scan and inbox load that settlement waits on.

**No Git or network work may run before launch settles**, however cheap it looks. Until 2026-08-02 boot ran `refreshShellStatusQuietly(forceRemote = true)` from a `LaunchedEffect(config)` at composition time. It read as a harmless "status refresh for the shell indicator", but `forceRemote` skips the 30 s debounce, making it a network `fetch` on every cold start, competing with the scan. Deferring it cut median launch-settled by **~840 ms (−19.8 %)** on a 1232-file vault — measured in [specs/performance/cold-start-debug-logbook.md](../performance/cold-start-debug-logbook.md) (H01). A "status refresh" that reaches the network is startup-path work; treat it as such.

## Note registry cache

Process-scoped [NoteRegistryCache](app/src/main/java/com/eskerra/go/data/notes/NoteRegistryCache.kt) in [MainActivity.kt](app/src/main/java/com/eskerra/go/MainActivity.kt) is the single source of truth for indexed note summaries across inbox, reader, and Today Hub.

Layers:

1. **In-memory** — `StateFlow<NoteRegistry?>`; lock-free reads while a refresh is in flight.
2. **Persisted snapshot** — [FileNoteRegistrySnapshotStore](app/src/main/java/com/eskerra/go/data/notes/FileNoteRegistrySnapshotStore.kt) under `filesDir/cache/note_registry_snapshot.json`, keyed by workspace fingerprint.
3. **Incremental scan** — [MarkdownNoteScanner](app/src/main/java/com/eskerra/go/data/notes/MarkdownNoteScanner.kt) reuses per-file summaries when `mtime` + `sizeBytes` are unchanged; [CoalescingNoteRegistryRepository](app/src/main/java/com/eskerra/go/data/notes/CoalescingNoteRegistryRepository.kt) deduplicates concurrent vault walks on home load.

Snapshot notes persist `sizeBytes` in [SnapshotNoteJsonCodec](app/src/main/java/com/eskerra/go/data/notes/SnapshotNoteJsonCodec.kt) (legacy snapshots without the field decode as `0`). After cold start, restored summaries therefore participate in incremental scan instead of forcing a full re-read of every file.

Read paths use [current](app/src/main/java/com/eskerra/go/data/notes/NoteRegistryCache.kt) when possible and refresh incrementally in the background:

- [LoadInboxSummaries](app/src/main/java/com/eskerra/go/core/usecase/LoadInboxSummaries.kt) — always refreshes (inbox SWR).
- [LoadNoteForReading](app/src/main/java/com/eskerra/go/core/usecase/LoadNoteForReading.kt) — serves cached registry on the critical path; cold miss awaits refresh; warm hit dispatches a background refresh throttled to at most once per `refreshThrottleMs` (default 30s), so repeated note opens do not each re-trigger a full vault walk.
- [LoadTodayHub](app/src/main/java/com/eskerra/go/core/usecase/LoadTodayHub.kt) — uses `current()` for snapshot restore, then background revalidation.

Write paths (`SaveNote`, `CreateInboxNote`, `DeleteInboxNotes`, successful manual sync) evict affected content where applicable and call incremental [refresh](app/src/main/java/com/eskerra/go/data/notes/NoteRegistryCache.kt) without [invalidate](app/src/main/java/com/eskerra/go/data/notes/NoteRegistryCache.kt), so the in-memory registry remains the memo base for the post-write scan.

[refresh](app/src/main/java/com/eskerra/go/data/notes/NoteRegistryCache.kt) persists a snapshot via [FileNoteRegistrySnapshotStore](app/src/main/java/com/eskerra/go/data/notes/FileNoteRegistrySnapshotStore.kt) on success; snapshot write failures are best-effort (`runCatching`) and do not fail the refresh.

Wiki-link opens use [NoteContentCache](app/src/main/java/com/eskerra/go/data/notes/NoteContentCache.kt) (bounded LRU, 64 entries, workspace-fingerprint scoped, generation-guarded against post-evict TOCTOU) with the shared [WarmNote](app/src/main/java/com/eskerra/go/core/usecase/WarmNote.kt) step: it warms both content and the [ParsedMarkdownCache](app/src/main/java/com/eskerra/go/data/notes/ParsedMarkdownCache.kt) (bounded LRU, 64 entries; parse on `Dispatchers.Default`; concurrent `get`/`warm` calls for the same body de-duplicate onto one in-flight parse) so a warm link tap can swap the note in atomically.

`WarmNote` is used two ways:
- **Background batches** — [NotePrefetchScheduler](app/src/main/java/com/eskerra/go/core/usecase/NotePrefetchScheduler.kt) is one process-wide instance (not per-note ViewModel-scoped, so switching notes cannot pile up background work): `submit` cancels any pending/in-flight batch and replaces it, so the newest note (or, once launch has settled, the Today Hub) always wins. Concurrency 2. Targets come from [PreparedMarkdownLinks](app/src/main/java/com/eskerra/go/core/markdown/PreparedMarkdownLinks.kt), which walks the *parsed* AST and resolves each link the same way [VaultMarkdownAnnotator](app/src/main/java/com/eskerra/go/ui/markdown/VaultMarkdownAnnotator.kt) does for a tap — not a separate regex scan — so prefetch never misses (or over-includes) a link the reader would actually resolve differently. [NoteReaderViewModel](app/src/main/java/com/eskerra/go/feature/note/NoteReaderViewModel.kt) submits the open note's linked notes ordered by [PrefetchLinkTargets.orderByViewport](app/src/main/java/com/eskerra/go/core/markdown/PrefetchLinkTargets.kt) — closest to what's actually scrolled into view first — and resubmits (debounced ~150ms) as `NoteScreen` reports scroll position via `onViewportChanged`.
- **The tap itself** — every note-opening tap (a link inside a note, an ambiguous-link pick, an inbox tile, a Today Hub cell link, a search result) routes through `NoteOpenGate.openNoteWithWarmBudget` (`app/src/main/java/com/eskerra/go/app/NoteOpenGate.kt`): it waits up to 150ms for `WarmNote` on the target before navigating, so a tap on an already-warm (or now-warmed) target gets an atomic title+body swap; a genuine cold miss still navigates once the budget elapses.

[NoteReaderViewModel](app/src/main/java/com/eskerra/go/feature/note/NoteReaderViewModel.kt) prepares the body (`ParsedMarkdownCache.get`) *before* publishing `Content`, so title and body always reach the screen in the same frame: a warm hit does not suspend, so there is never a title-before-body flash, and a note already on the back stack re-shows instantly with its scroll position intact (the body was never empty at first layout, so the restored scroll offset is never clamped to 0).

**Home-screen prefetch** ([AppBootEffects](app/src/main/java/com/eskerra/go/app/AppBootEffects.kt)): strictly after `launchSettled` (one frame past settle, plus a fixed delay — `HOME_PREFETCH_DELAY_MS`), the loaded week row's links (via [TodayHubPrefetchTargets](app/src/main/java/com/eskerra/go/feature/todayhub/TodayHubPrefetchTargets.kt)) are submitted, in one batch, to the same `NotePrefetchScheduler`. This never sits on the startup path — `shouldSubmitHomePrefetch` gates it on `launchSettled` — and is automatically superseded the moment any note is opened, since `submit` always replaces the previous batch.

**Noteflow switch** ([TodayHubViewModel](app/src/main/java/com/eskerra/go/feature/todayhub/TodayHubViewModel.kt)): a switch paints from the in-memory registry, the last discovered `.flow` files and the shared content/parse caches, then runs the full scan and publishes again only if something changed. Hub, week row and inbox filter change in the same frame. After each completed full load (so never before `launchSettled`) up to 8 other hubs are parsed ahead, one at a time.

**Lazy note rendering** ([NoteScreen](app/src/main/java/com/eskerra/go/feature/note/NoteScreen.kt)): the reader is a single `LazyColumn` (title, path/Edit, then the body), not a `Column`, so a long note only composes what's on or near screen — measured to be the dominant remaining cost after everything above (a warm cache hit still leaves the whole body's first-frame composition uncounted; see specs/performance/note-switching-logbook.md's 2026-09-27 device-log entry). [LazyNoteBlocks](app/src/main/java/com/eskerra/go/core/markdown/LazyNoteBlocks.kt) splits a `PreparedMarkdown`'s parsed AST into small `PreparedSegment`s — one per top-level block, and a large **unordered** list additionally chunked into groups of `LIST_ITEM_CHUNK_SIZE` (ordered lists are left whole; a numbered marker can depend on position). Every resulting segment still renders through the exact same `Markdown(state, colors, typography, annotator, components, modifier)` call the renderer already used for the whole note — now factored into [VaultMarkdownSegmentContent](app/src/main/java/com/eskerra/go/ui/markdown/VaultMarkdownSegmentContent.kt), shared by Home and `NoteScreen` — so no new `CompositionLocal` wiring was introduced. The viewport signal for `NotePrefetchScheduler` ordering now comes from `LazyListState.layoutInfo.visibleItemsInfo` (a fraction of segment index, not scroll pixels).

**Lazy Home** ([TodayHubScreen](app/src/main/java/com/eskerra/go/feature/todayhub/TodayHubScreen.kt)): the noteflow is not one item in Home's `LazyColumn` but one per block of text, so opening Home or switching noteflow costs what is on screen, not what the noteflow holds. This is not staged rendering: everything visible is composed in the same frame. Two rules keep it that way. The published state carries its text parsed and cut up ([HubMarkdown](app/src/main/java/com/eskerra/go/feature/todayhub/HubMarkdown.kt)), so painting never depends on what the shared parse cache still holds; and the list state belongs to one hub, so another hub starts at the top without a scroll afterwards. [SeamlessBlocks](app/src/main/java/com/eskerra/go/core/markdown/SeamlessBlocks.kt) does the cutting and keeps the spacing equal to the uncut text. Measurements: specs/performance/noteflow-switch-logbook.md, H04.

## Inbox snapshot cache

[FileInboxSnapshotStore](app/src/main/java/com/eskerra/go/data/notes/FileInboxSnapshotStore.kt) persists the last inbox summary list under `filesDir/cache/inbox_snapshot.json`, keyed by workspace fingerprint. This remains the cold-start path for the inbox list until a later consolidation to `registry.inboxSummaries` only.

- **Cold start:** show cached list with `isRefreshing = true`, scan in background, then replace only when data differs (see SWR below).
- **No cache:** keep existing full-screen inbox loading behavior.
- **Scan failure with cache:** keep cached list visible; do not replace with error.
- **Invalidation:** fingerprint mismatch ignores stale file; successful scan overwrites snapshot.
- **Empty inbox:** a valid snapshot uses `"summaries":[]` and round-trips to an empty list (cache hit on next cold start).

Inbox ordering after refresh remains last-modified descending per [app-contract.md](app-contract.md).

### Inbox stale-while-revalidate (SWR)

[InboxViewModel](app/src/main/java/com/eskerra/go/feature/inbox/InboxViewModel.kt) compares the refreshed inbox list to the list already on screen. When equal, it clears `isRefreshing` without replacing the `notes` list reference — no reflow after splash.

The debounced `showRefreshIndicator` (~300 ms) stays off when revalidation finishes quickly (typical with incremental scan + cache hit).

## Launch UX

Cold start dismisses the Android splash screen (inset foreground via `drawable/ic_splash_logo`, on
`#000000`) when the `ShellNewNoteInput` has completed its first layout. The input is ready for the
first tap but deliberately does not autofocus. Inbox and Today Hub then paint from their snapshots
or quiet placeholders while **launch settled** continues to gate deferred work.

Home itself appears in one step: `NoteflowHomeScreen` stays blank until the Today Hub
has left `Loading`, for at most 400 ms, and the hub snapshot's Markdown is parsed (alongside the
registry read) before the hub is published. An inbox that has not been read yet is blank, never
"All clear".

The stored choice between noteflow and [Board](boards.md) is read from the same DataStore as the
active hub. Until it is known neither Home nor the compose pill is drawn, so the splash covers that
read. On a Board, which has no pill, the tab bar marks the input ready, and Home counts as ready after at
most 400 ms.

**Launch settled** means:

1. App gate is not `Loading` (`NeedsSetup` or `Ready`).
2. When `Ready`, the screen the app opened on has its content: Home on a cold start, or the restored top of the back stack after recreation or process death. Home, the inbox page, reader and editor report this once they leave `Loading`; other routes on composition. Settlement must never depend on a screen that is not composed.
3. When `Ready`, Today Hub UI is `Content`, `Empty`, or `Error` — not `Loading` (wired via `onTodayHubUiStateChanged` from the shared Today Hub owner in [App.kt](app/src/main/java/com/eskerra/go/app/App.kt) through [AppRoot.kt](app/src/main/java/com/eskerra/go/app/AppRoot.kt)).
4. At least one layout frame has passed (`awaitFrame()`), plus a minimum hold of ~150ms to avoid subliminal flicker on fast devices.

Implementation:

- [MainActivity.kt](app/src/main/java/com/eskerra/go/MainActivity.kt) — `setKeepOnScreenCondition` releases at the input-ready trace mark; setup still releases through launch settlement.
- [TodayHubViewModel.restoreSnapshot()](app/src/main/java/com/eskerra/go/feature/todayhub/TodayHubViewModel.kt) paints a persisted Today Hub snapshot even when the note registry has not restored yet; it uses an empty temporary registry until background revalidation supplies link-resolution data. A notification's resolved hub selection queues until `AppTodayHubEffects` starts the deferred refresh after settlement and a frame; a later selection cancels the older default load, so notification activation adds no pre-settlement registry or marker scan and cannot be overwritten by that older load.
- The Today Hub snapshot is keyed by workspace identity (path, setup time, branch), not by Git HEAD: every write and sync commits, and the snapshot names the workspace in the header before any refresh. The header ([WorkspaceHeaderState](app/src/main/java/com/eskerra/go/feature/todayhub/WorkspaceHeaderState.kt)) is held apart from the hub's loading state and is not blanked once known. Before the first snapshot exists (first start after setup, or after a snapshot key change) it is empty until the first load.
- Snapshots are kept per repository. The only cost of several repositories before settlement is decoding their list; the sync state of the others is read after it.
- Gate `Loading` renders an empty surface (no spinner); splash covers it.
- Shell sync FAB maps `SyncUiState.Loading` to no indicator (quiet shell refresh per [sync-hardening-and-recovery.md](sync-hardening-and-recovery.md)).
- Inbox background rescan uses debounced `showRefreshIndicator` (~300ms) so fast cache-hit refreshes stay silent. “No reflow” holds only when the relevant snapshots exist.

## Out of scope

- Periodic WorkManager sync is scheduled after launch settlement and must not delay first render.
