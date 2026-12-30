# feature/todayhub

## Purpose

The Today Hub (spec §11): pick a `Today.md` hub, and page
through one week of rows at a time. The slice orchestrates and renders only —
week math, stem parsing, and navigation windows live in `core/todayhub`, and
every read goes through `LoadTodayHub` / `LoadTodayHubRow`.

## Key files

- `TodayHubViewModel.kt` — owns the state flow, the selected week, and the
  active-hub persistence.
- `TodayHubUiState.kt` — `Loading` / `Empty` / `Error` / `Content`; `Empty`
  means "index ready, no `Today.md` anywhere", not "not loaded yet".
- `WeekSelection.kt` — the picked week (it survives reloads) and the one-time `WeekReveal`.
- `WeekRevealEffect.kt` / `HubItemPositions.kt` — scroll to and highlight an opened week line.
  `HubItemPositions` mirrors the items of `todayHubItems`; change both together.
- `HubMarkdown.kt` — a hub text parsed and cut into blocks, carried by the state.
- `NoteflowHomeScreen.kt` — Home: the hub items under the workspace title.
- `WeekHeader.kt` — names the shown week, moves between weeks and returns to the current one.
- `TodayHubScreen.kt` — week header and hub columns, as separate items of Home's `LazyColumn`.
  The last item holds the Edit button, which opens the week file in `feature/editor`.
  The title above them, which also switches hubs, is `app/ShellWorkspaceTitle.kt`.
- `TodayHubWeekProgressStrip.kt` — the week header's bar; segment `widthPx` is
  consumed as a layout **weight**, so the merged weekend is twice as wide.

## State owner

`TodayHubViewModel` is the single source of truth. Three jobs are tracked —
`loadJob`, `rowJob` (week steps) and `warmJob` (parsing the other hubs ahead) —
and all are cancelled before a reload, so a fast hub switch cannot let a late
row overwrite the newer one. A week step's row is additionally guarded by
`if (loaded?.selectedStem == stem)`: keep both the cancel and the stem check,
they cover different races.

A hub and its week row are published in **one** state update (`showHub`), with
their Markdown already parsed. A switch first shows `LoadTodayHub.cached` from
memory and then runs the full load, which publishes only when something changed.
Do not split this into steps again: each extra update is a visible pop-in.
A week step works the same way: the old week stays until the new row is read, or
until the 200 ms spinner takes over.

The hub must stay many small list items. Put back into one item, Home takes
longer the longer the noteflow is (logbook H04). Item keys include the week, and
the scroll position belongs to one hub (`rememberHomeListState`).

## Tests to run

`./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.todayhub.*"`

`TodayHubViewModelTest.kt` injects `today: () -> LocalDate` and fake stores, so
week behavior is deterministic with no Android framework, clock, or real
filesystem. Any change to week selection needs a test at a pinned date.

## What not to touch

- **The boot path.** `restoreSnapshot()` paints from the persisted snapshot
  *before* the real load, and `load()` deliberately does not fall back to
  `Loading` once `Content` is on screen — that is what stops the hub flashing
  empty on cold start (`specs/architecture/boot-optimization.md`). Do not
  "simplify" the snapshot-first branch or the retained-row logic in
  `showHub`.
- **`saveSnapshotIfCurrentWeek()`** — the snapshot must only ever hold the
  current week; persisting a browsed past week would restore the user into the
  wrong week on next launch.
- **The 200 ms `ROW_NAV_LOADING_DELAY_MS` spinner** — the delay exists so fast
  week steps never flash a spinner (spec §11.4). Removing the delay is a
  product change, not a cleanup.
- `resetToCurrentWeek()`'s `Boolean` return is a contract: `app/ShellTabs.kt`
  lets Home start at its top only when it returns `true`.
- Week math (`TodayHubWeeks`, `TodayHubNavigation`, `TodayHubLabels`) is shared
  `core` — extend it there, never re-implement stem or progress math here.

See [`specs/adr/001-hybrid-layering-and-feature-slices.md`](../../../../../../../../../specs/adr/001-hybrid-layering-and-feature-slices.md)
for the placement rules this slice follows.
